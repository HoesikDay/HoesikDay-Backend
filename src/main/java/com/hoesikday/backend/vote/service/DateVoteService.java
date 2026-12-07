package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.vote.dto.DateOptionResponse;
import com.hoesikday.backend.vote.dto.DateOptionsResponse;
import com.hoesikday.backend.vote.dto.VoterResponse;
import com.hoesikday.backend.vote.entity.DateOption;
import com.hoesikday.backend.vote.entity.DateVote;
import com.hoesikday.backend.vote.entity.VoteAnswer;
import com.hoesikday.backend.vote.exception.VoteErrorCode;
import com.hoesikday.backend.vote.exception.VoteException;
import com.hoesikday.backend.vote.repository.DateOptionRepository;
import com.hoesikday.backend.vote.repository.DateVoteRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 날짜 후보 추가·삭제와 날짜 투표 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DateVoteService {

	/** 투표 현황 순서: 돼요 많은 순 → 애매해요 적은 순 → 날짜 빠른 순 */
	private static final Comparator<DateOptionResponse> OPTION_ORDER = Comparator
		.comparingInt(DateOptionResponse::yesCount).reversed()
		.thenComparingInt(DateOptionResponse::maybeCount)
		.thenComparing(DateOptionResponse::date);

	/** 멤버 목록 순서: 방장 먼저, 그다음 참여한 순서 (회식 상세와 같다) */
	private static final Comparator<RoomMember> MEMBER_ORDER = Comparator
		.comparing((RoomMember member) -> !member.isHost())
		.thenComparing(RoomMember::getJoinedAt)
		.thenComparing(RoomMember::getId);

	private final RoomAccess roomAccess;
	private final RoomMemberRepository roomMemberRepository;
	private final DateOptionRepository dateOptionRepository;
	private final DateVoteRepository dateVoteRepository;
	private final Clock clock;

	/** 날짜 후보 목록과 투표 현황 */
	public DateOptionsResponse getDateOptions(Long userId, Long roomId) {
		return buildResponse(roomAccess.activeMember(roomId, userId));
	}

	/**
	 * 날짜 후보를 추가한다. 공식 회식은 방장만, 번개는 참여자 전원이 추가할 수 있다.
	 *
	 * @throws VoteException 지난 날짜면 400, 이미 있는 날짜면 409
	 * @throws RoomException 참여 중이 아니면 404, 공식 회식에서 방장이 아니면 403
	 */
	@Transactional
	public DateOptionsResponse addDateOption(Long userId, Long roomId, LocalDate date) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		requireCanManageOptions(me);
		Room room = me.getRoom();
		if (date.isBefore(LocalDate.now(clock))) {
			throw new VoteException(VoteErrorCode.PAST_DATE);
		}
		if (dateOptionRepository.existsByRoomAndDate(room, date)) {
			throw new VoteException(VoteErrorCode.DUPLICATE_DATE);
		}
		try {
			// 같은 날짜를 동시에 추가하면 둘 다 위의 확인을 통과한다. 그때는 부분 유니크 인덱스(schema.sql)가 막고 409로 돌려준다
			dateOptionRepository.saveAndFlush(DateOption.builder().room(room).addedBy(me).date(date).build());
		} catch (DataIntegrityViolationException e) {
			throw new VoteException(VoteErrorCode.DUPLICATE_DATE);
		}
		return buildResponse(me);
	}

	/**
	 * 날짜 후보를 삭제한다 (soft delete). 권한은 추가와 같다. 확정된 날짜는 삭제할 수 없다.
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404, 확정된 날짜면 409
	 * @throws RoomException 참여 중이 아니면 404, 공식 회식에서 방장이 아니면 403
	 */
	@Transactional
	public DateOptionsResponse deleteDateOption(Long userId, Long roomId, Long dateOptionId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		requireCanManageOptions(me);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		if (isConfirmed(me.getRoom(), option)) {
			throw new VoteException(VoteErrorCode.CONFIRMED_DATE);
		}
		option.delete();
		return buildResponse(me);
	}

	/**
	 * 이 후보의 내 응답을 저장하거나 바꾼다. 불참 중이면 할 수 없다.
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404, 불참 중이면 409
	 * @throws RoomException 참여 중이 아니면 404
	 */
	@Transactional
	public DateOptionsResponse vote(Long userId, Long roomId, Long dateOptionId, VoteAnswer answer) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		requireAttending(me);
		dateVoteRepository.upsert(option.getId(), me.getId(), answer.name(), LocalDateTime.now(clock));
		return buildResponse(me);
	}

	/**
	 * 이 후보의 내 응답을 취소한다 (미응답으로 되돌린다). 불참 중이면 할 수 없다. 응답이 없었어도 성공으로 본다.
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404, 불참 중이면 409
	 * @throws RoomException 참여 중이 아니면 404
	 */
	@Transactional
	public DateOptionsResponse cancelVote(Long userId, Long roomId, Long dateOptionId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		requireAttending(me);
		dateVoteRepository.deleteVote(option, me);
		return buildResponse(me);
	}

	/**
	 * 이 후보에 아직 응답하지 않은 멤버 (참석 중인 멤버만, 방장 먼저 → 참여한 순서).
	 * 익명이어도 보여준다: 응답하지 않았다는 것만 알 수 있고 무엇을 골랐는지는 드러나지 않는다.
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404
	 * @throws RoomException 참여 중이 아니면 404
	 */
	public List<VoterResponse> getNonVoters(Long userId, Long roomId, Long dateOptionId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		Set<Long> voterIds = new HashSet<>(dateVoteRepository.findVoterIds(option));
		return roomMemberRepository.findActiveMembersWithUser(me.getRoom()).stream()
			.filter(RoomMember::isAttending)
			.filter(member -> !voterIds.contains(member.getId()))
			.sorted(MEMBER_ORDER)
			.map(member -> VoterResponse.of(member, me.getId()))
			.toList();
	}

	/**
	 * 투표 현황을 만든다. 쿼리는 멤버·후보·응답 세 번이고, 후보·멤버 수와 상관없이 늘지 않는다.
	 * <ul>
	 *   <li>집계·이름 목록에는 지금 참석 중인 멤버의 응답만 넣는다 (나간 멤버, 불참 멤버 제외)</li>
	 *   <li>익명이면 애매해요·안 돼요 이름을 빼고, 필수 멤버의 안 돼요만 남긴다</li>
	 * </ul>
	 */
	private DateOptionsResponse buildResponse(RoomMember me) {
		Room room = me.getRoom();
		boolean anonymous = isAnonymous(room);
		List<RoomMember> voters = roomMemberRepository.findActiveMembersWithUser(room).stream()
			.filter(RoomMember::isAttending)
			.sorted(MEMBER_ORDER)
			.toList();
		Map<Long, RoomMember> votersById = voters.stream()
			.collect(Collectors.toMap(RoomMember::getId, Function.identity()));
		// 후보 ID → (멤버 ID → 응답). 지금 투표할 수 있는 멤버의 응답만 남긴다
		Map<Long, Map<Long, VoteAnswer>> answersByOption = dateVoteRepository.findByRoom(room).stream()
			.filter(vote -> votersById.containsKey(vote.getRoomMember().getId()))
			.collect(Collectors.groupingBy(vote -> vote.getDateOption().getId(),
				Collectors.toMap(vote -> vote.getRoomMember().getId(), DateVote::getAnswer)));

		List<DateOptionResponse> options = dateOptionRepository.findByRoom(room).stream()
			.map(option -> toResponse(option, isConfirmed(room, option), voters,
				answersByOption.getOrDefault(option.getId(), Map.of()), me.getId(), anonymous))
			.sorted(OPTION_ORDER)
			.toList();
		return new DateOptionsResponse(anonymous, canManageOptions(me), me.isAttending(), voters.size(), options);
	}

	private static DateOptionResponse toResponse(DateOption option, boolean confirmed, List<RoomMember> voters,
		Map<Long, VoteAnswer> answers, Long myMemberId, boolean anonymous) {
		List<RoomMember> yes = votersWith(voters, answers, VoteAnswer.YES);
		List<RoomMember> maybe = votersWith(voters, answers, VoteAnswer.MAYBE);
		List<RoomMember> no = votersWith(voters, answers, VoteAnswer.NO);
		// 익명이어도 필수 멤버의 "안 돼요"는 보여준다 (그날은 필수 멤버가 못 온다는 것을 알아야 한다)
		List<RoomMember> shownNo = anonymous ? no.stream().filter(RoomMember::isRequired).toList() : no;
		List<RoomMember> shownMaybe = anonymous ? List.of() : maybe;
		return new DateOptionResponse(
			option.getId(),
			option.getDate(),
			confirmed,
			yes.size(),
			maybe.size(),
			no.size(),
			voters.size() - answers.size(),
			toVoters(yes, myMemberId),
			toVoters(shownMaybe, myMemberId),
			toVoters(shownNo, myMemberId),
			no.stream().anyMatch(RoomMember::isRequired),
			answers.get(myMemberId));
	}

	private static List<RoomMember> votersWith(List<RoomMember> voters, Map<Long, VoteAnswer> answers,
		VoteAnswer answer) {
		return voters.stream().filter(member -> answers.get(member.getId()) == answer).toList();
	}

	private static List<VoterResponse> toVoters(List<RoomMember> members, Long myMemberId) {
		return members.stream().map(member -> VoterResponse.of(member, myMemberId)).toList();
	}

	/** 이 회식의 (삭제하지 않은) 날짜 후보. 다른 회식의 후보 ID면 없는 후보로 본다 */
	private DateOption findOption(Room room, Long dateOptionId) {
		return dateOptionRepository.findById(dateOptionId)
			.filter(option -> option.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.DATE_OPTION_NOT_FOUND));
	}

	/** 확정된 후보인지. 확정 후보는 ID만 비교하므로 프록시를 초기화하지 않는다 (추가 쿼리 없음) */
	private static boolean isConfirmed(Room room, DateOption option) {
		DateOption confirmed = room.getConfirmedDateOption();
		return confirmed != null && confirmed.getId().equals(option.getId());
	}

	/** 익명은 공식 회식에만 있다 */
	private static boolean isAnonymous(Room room) {
		return room.getType() == RoomType.OFFICIAL && room.isAnonymous();
	}

	/** 날짜 후보 추가·삭제 권한: 공식 회식은 방장만, 번개는 참여자 전원 */
	private static boolean canManageOptions(RoomMember member) {
		return member.getRoom().getType() == RoomType.FLASH || member.isHost();
	}

	/** 불참(attending=false) 중에는 투표·변경·취소를 할 수 없다. 이미 한 응답은 보관하고 집계에서만 뺀다 */
	private static void requireAttending(RoomMember member) {
		if (!member.isAttending()) {
			throw new VoteException(VoteErrorCode.NOT_ATTENDING);
		}
	}

	private static void requireCanManageOptions(RoomMember member) {
		if (!canManageOptions(member)) {
			throw new RoomException(RoomErrorCode.HOST_ONLY);
		}
	}
}
