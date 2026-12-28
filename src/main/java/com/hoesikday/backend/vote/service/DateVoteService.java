package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.event.RoomChangedEvent;
import com.hoesikday.backend.room.event.RoomEventType;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DateVoteService {

	/** 돼요 많은 순 → 애매해요 적은 순 → 날짜 빠른 순 */
	private static final Comparator<DateOptionResponse> OPTION_ORDER = Comparator
		.comparingInt(DateOptionResponse::yesCount).reversed()
		.thenComparingInt(DateOptionResponse::maybeCount)
		.thenComparing(DateOptionResponse::date);

	private final RoomAccess roomAccess;
	private final RoomMemberRepository roomMemberRepository;
	private final DateOptionRepository dateOptionRepository;
	private final DateVoteRepository dateVoteRepository;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	public DateOptionsResponse getDateOptions(Long userId, Long roomId) {
		return buildResponse(roomAccess.activeMember(roomId, userId));
	}

	/** 공식 회식은 방장만, 번개는 참여자 전원 가능 */
	@Transactional
	public DateOptionsResponse addDateOption(Long userId, Long roomId, LocalDate date) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VoteRules.requireCanAddCandidates(me);
		Room room = me.getRoom();
		VoteRules.requireOpen(room);
		if (date.isBefore(LocalDate.now(clock))) {
			throw new VoteException(VoteErrorCode.PAST_DATE);
		}
		if (dateOptionRepository.existsByRoomAndDate(room, date)) {
			throw new VoteException(VoteErrorCode.DUPLICATE_DATE);
		}
		try {
			// 같은 날짜를 동시에 추가하면 부분 유니크 인덱스(schema.sql)가 막고 409로 응답
			dateOptionRepository.saveAndFlush(DateOption.builder().room(room).addedBy(me).date(date).build());
		} catch (DataIntegrityViolationException e) {
			throw new VoteException(VoteErrorCode.DUPLICATE_DATE);
		}
		return changed(me);
	}

	/** soft delete, 권한은 추가와 동일 */
	@Transactional
	public DateOptionsResponse deleteDateOption(Long userId, Long roomId, Long dateOptionId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VoteRules.requireCanAddCandidates(me);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		VoteRules.requireOpen(me.getRoom());
		option.delete();
		return changed(me);
	}

	/** 첫 응답과 변경 모두 처리 */
	@Transactional
	public DateOptionsResponse vote(Long userId, Long roomId, Long dateOptionId, VoteAnswer answer) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		VoteRules.requireOpen(me.getRoom());
		VoteRules.requireAttending(me);
		dateVoteRepository.upsert(option.getId(), me.getId(), answer.name(), LocalDateTime.now(clock));
		return changed(me);
	}

	/** 미응답으로 변경, 응답이 없었어도 성공 */
	@Transactional
	public DateOptionsResponse cancelVote(Long userId, Long roomId, Long dateOptionId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		VoteRules.requireOpen(me.getRoom());
		VoteRules.requireAttending(me);
		dateVoteRepository.deleteVote(option, me);
		return changed(me);
	}

	/** 참석 중인 멤버만 조회. 무엇을 골랐는지는 드러나지 않아 익명이어도 이름 표시 */
	public List<VoterResponse> getNonVoters(Long userId, Long roomId, Long dateOptionId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		DateOption option = findOption(me.getRoom(), dateOptionId);
		Set<Long> voterIds = new HashSet<>(dateVoteRepository.findVoterIds(option));
		return roomMemberRepository.findActiveMembersWithUser(me.getRoom()).stream()
			.filter(RoomMember::isAttending)
			.filter(member -> !voterIds.contains(member.getId()))
			.sorted(RoomMember.DISPLAY_ORDER)
			.map(member -> VoterResponse.of(member, me.getId()))
			.toList();
	}

	/** 커밋 뒤 회식방 구독자에게 변경을 알리고 응답 생성 */
	private DateOptionsResponse changed(RoomMember me) {
		eventPublisher.publishEvent(RoomChangedEvent.of(me.getRoom().getId(),
			RoomEventType.DATE_OPTIONS_CHANGED));
		return buildResponse(me);
	}

	/**
	 * 쿼리는 멤버·후보·응답 3번으로 고정, 지금 참석 중인 멤버의 응답만 집계.
	 * 익명이면 필수 멤버의 안 돼요를 제외한 애매해요·안 돼요 이름 숨김
	 */
	private DateOptionsResponse buildResponse(RoomMember me) {
		Room room = me.getRoom();
		boolean anonymous = isAnonymous(room);
		List<RoomMember> voters = roomMemberRepository.findActiveMembersWithUser(room).stream()
			.filter(RoomMember::isAttending)
			.sorted(RoomMember.DISPLAY_ORDER)
			.toList();
		Map<Long, RoomMember> votersById = voters.stream()
			.collect(Collectors.toMap(RoomMember::getId, Function.identity()));
		// 후보 ID → (멤버 ID → 응답), 지금 참석 중인 멤버만 포함
		Map<Long, Map<Long, VoteAnswer>> answersByOption = dateVoteRepository.findByRoom(room).stream()
			.filter(vote -> votersById.containsKey(vote.getRoomMember().getId()))
			.collect(Collectors.groupingBy(vote -> vote.getDateOption().getId(),
				Collectors.toMap(vote -> vote.getRoomMember().getId(), DateVote::getAnswer)));

		List<DateOptionResponse> options = dateOptionRepository.findByRoom(room).stream()
			.map(option -> toResponse(option, isConfirmed(room, option), voters,
				answersByOption.getOrDefault(option.getId(), Map.of()), me.getId(), anonymous))
			.sorted(OPTION_ORDER)
			.toList();
		boolean open = VoteRules.isOpen(room);
		return new DateOptionsResponse(anonymous, !open, VoteRules.canAddCandidatesNow(me),
			open && me.isAttending(), voters.size(), options);
	}

	private static DateOptionResponse toResponse(DateOption option, boolean confirmed, List<RoomMember> voters,
		Map<Long, VoteAnswer> answers, Long myMemberId, boolean anonymous) {
		List<RoomMember> yes = votersWith(voters, answers, VoteAnswer.YES);
		List<RoomMember> maybe = votersWith(voters, answers, VoteAnswer.MAYBE);
		List<RoomMember> no = votersWith(voters, answers, VoteAnswer.NO);
		// 필수 멤버가 못 오는 날을 알 수 있도록, 익명이어도 필수 멤버의 "안 돼요"는 표시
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

	/** 다른 회식의 후보 ID면 없는 후보로 처리 */
	private DateOption findOption(Room room, Long dateOptionId) {
		return dateOptionRepository.findById(dateOptionId)
			.filter(option -> option.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.DATE_OPTION_NOT_FOUND));
	}

	/** ID만 비교해 프록시 초기화 없음 (추가 쿼리 방지) */
	private static boolean isConfirmed(Room room, DateOption option) {
		DateOption confirmed = room.getConfirmedDateOption();
		return confirmed != null && confirmed.getId().equals(option.getId());
	}

	/** 익명은 공식 회식 전용 */
	private static boolean isAnonymous(Room room) {
		return room.getType() == RoomType.OFFICIAL && room.isAnonymous();
	}

}
