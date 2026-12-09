package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.restaurant.entity.Restaurant;
import com.hoesikday.backend.restaurant.exception.RestaurantErrorCode;
import com.hoesikday.backend.restaurant.exception.RestaurantException;
import com.hoesikday.backend.restaurant.repository.RestaurantRepository;
import com.hoesikday.backend.restaurant.service.RestaurantService;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.event.RoomChangedEvent;
import com.hoesikday.backend.room.event.RoomEventType;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.transit.dto.StationSummaryResponse;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.exception.TransitErrorCode;
import com.hoesikday.backend.transit.exception.TransitException;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.dto.VenueCandidateResponse;
import com.hoesikday.backend.vote.dto.VenueCandidatesResponse;
import com.hoesikday.backend.vote.dto.VoterResponse;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import com.hoesikday.backend.vote.entity.VenueVoteId;
import com.hoesikday.backend.vote.exception.VoteErrorCode;
import com.hoesikday.backend.vote.exception.VoteException;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import com.hoesikday.backend.vote.repository.VenueVoteRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 장소 후보 추가·삭제와 장소 투표 (좋아요 방식, 한 사람이 여러 후보에 투표할 수 있다) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VenueVoteService {

	/** 후보 순서: 표 많은 순 → 먼저 올린 순 */
	private static final Comparator<VenueCandidateResponse> CANDIDATE_ORDER = Comparator
		.comparingInt(VenueCandidateResponse::voteCount).reversed()
		.thenComparing(VenueCandidateResponse::addedAt)
		.thenComparing(VenueCandidateResponse::candidateId);

	private final RoomAccess roomAccess;
	private final RoomMemberRepository roomMemberRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final VenueVoteRepository venueVoteRepository;
	private final RestaurantRepository restaurantRepository;
	private final SubwayStationRepository subwayStationRepository;
	private final StationService stationService;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	/** 장소 후보 목록과 투표 현황 */
	public VenueCandidatesResponse getCandidates(Long userId, Long roomId) {
		return buildResponse(roomAccess.activeMember(roomId, userId));
	}

	/**
	 * 장소 후보를 올린다. 공식 회식은 방장만, 번개는 참여자 전원이 올릴 수 있다.
	 *
	 * @throws VoteException       검색한 가게·직접 입력 중 하나로 오지 않았으면 400, 이미 올린 가게·확정된 회식이면 409
	 * @throws RestaurantException 없거나 폐업한 음식점이면 404
	 * @throws TransitException    없는 역이면 404
	 * @throws RoomException       참여 중이 아니면 404, 공식 회식에서 방장이 아니면 403
	 */
	@Transactional
	public VenueCandidatesResponse addCandidate(Long userId, Long roomId, AddVenueCandidateRequest request) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VoteRules.requireCanAddCandidates(me);
		VoteRules.requireOpen(me.getRoom());
		VenueCandidate candidate = request.fromSearch() ? fromSearch(me, request) : manual(me, request);
		try {
			// 같은 가게를 동시에 올리면 둘 다 중복 확인을 통과한다. 그때는 부분 유니크 인덱스(schema.sql)가 막고 409로 돌려준다
			venueCandidateRepository.saveAndFlush(candidate);
		} catch (DataIntegrityViolationException e) {
			throw new VoteException(VoteErrorCode.DUPLICATE_VENUE);
		}
		return changed(me);
	}

	/**
	 * 장소 후보를 삭제한다 (soft delete). 방장은 모든 후보를, 번개에서는 내가 올린 후보만 지울 수 있다.
	 * 확정된 회식에서는 지울 수 없다. 후보에 받은 표는 지우지 않는다 (후보가 목록에서 빠지므로 집계에도 나오지 않는다).
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404, 번개에서 남이 올린 후보면 403, 확정된 회식이면 409
	 * @throws RoomException 참여 중이 아니면 404, 공식 회식에서 방장이 아니면 403
	 */
	@Transactional
	public VenueCandidatesResponse deleteCandidate(Long userId, Long roomId, Long candidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VoteRules.requireCanAddCandidates(me);
		VenueCandidate candidate = findCandidate(me.getRoom(), candidateId);
		if (!me.isHost() && !isAddedBy(candidate, me)) {
			throw new VoteException(VoteErrorCode.NOT_CANDIDATE_OWNER);
		}
		VoteRules.requireOpen(me.getRoom());
		candidate.delete();
		return changed(me);
	}

	/**
	 * 이 후보에 투표한다. 이미 투표했으면 그대로 둔다. 확정된 회식이거나 불참 중이면 할 수 없다.
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404, 확정된 회식·불참 중이면 409
	 * @throws RoomException 참여 중이 아니면 404
	 */
	@Transactional
	public VenueCandidatesResponse vote(Long userId, Long roomId, Long candidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VenueCandidate candidate = findCandidate(me.getRoom(), candidateId);
		VoteRules.requireOpen(me.getRoom());
		VoteRules.requireAttending(me);
		venueVoteRepository.insertIfAbsent(candidate.getId(), me.getId(), LocalDateTime.now(clock));
		return changed(me);
	}

	/**
	 * 이 후보의 내 표를 취소한다. 투표하지 않았어도 성공으로 본다. 확정된 회식이거나 불참 중이면 할 수 없다.
	 *
	 * @throws VoteException 이 회식의 후보가 아니면 404, 확정된 회식·불참 중이면 409
	 * @throws RoomException 참여 중이 아니면 404
	 */
	@Transactional
	public VenueCandidatesResponse cancelVote(Long userId, Long roomId, Long candidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VenueCandidate candidate = findCandidate(me.getRoom(), candidateId);
		VoteRules.requireOpen(me.getRoom());
		VoteRules.requireAttending(me);
		venueVoteRepository.deleteVote(candidate, me);
		return changed(me);
	}

	/** 검색으로 고른 가게: 이름·종류는 음식점 값을 복사하고, 가까운 역은 지금 계산해 저장한다 */
	private VenueCandidate fromSearch(RoomMember me, AddVenueCandidateRequest request) {
		if (request.hasManualFields()) {
			throw new VoteException(VoteErrorCode.VENUE_INPUT_INVALID);
		}
		Restaurant restaurant = restaurantRepository.findById(request.restaurantId())
			.orElseThrow(() -> new RestaurantException(RestaurantErrorCode.RESTAURANT_NOT_FOUND));
		if (venueCandidateRepository.findRestaurantIds(me.getRoom().getId()).contains(restaurant.getId())) {
			throw new VoteException(VoteErrorCode.DUPLICATE_VENUE);
		}
		SubwayStation station = subwayStationRepository.findNearest(GeoPoints.latitude(restaurant.getLocation()),
				GeoPoints.longitude(restaurant.getLocation()), RestaurantService.STATION_MAX_METERS)
			.map(stationService::representativeOf)
			.orElse(null);
		return VenueCandidate.builder()
			.room(me.getRoom())
			.addedBy(me)
			.restaurant(restaurant)
			.name(restaurant.getDisplayName())
			.category(restaurant.getCategory())
			.station(station)
			.pricePerPerson(request.pricePerPerson())
			.mapUrl(blankToNull(request.mapUrl()))
			.build();
	}

	/** 직접 입력: 이름·가까운 역·종류가 모두 있어야 한다. 역은 대표 역(역 검색의 stationId)으로 저장한다 */
	private VenueCandidate manual(RoomMember me, AddVenueCandidateRequest request) {
		if (!request.hasAllManualFields()) {
			throw new VoteException(VoteErrorCode.VENUE_INPUT_INVALID);
		}
		SubwayStation station = stationService.representativeOf(subwayStationRepository.findById(request.stationId())
			.orElseThrow(() -> new TransitException(TransitErrorCode.SUBWAY_STATION_NOT_FOUND)));
		return VenueCandidate.builder()
			.room(me.getRoom())
			.addedBy(me)
			.name(request.name().strip())
			.category(request.category())
			.station(station)
			.pricePerPerson(request.pricePerPerson())
			.mapUrl(blankToNull(request.mapUrl()))
			.build();
	}

	/** 회식방 구독자에게 장소 후보가 바뀌었다고 알리고(트랜잭션 커밋 뒤에 보낸다) 응답을 만든다 */
	private VenueCandidatesResponse changed(RoomMember me) {
		eventPublisher.publishEvent(RoomChangedEvent.of(me.getRoom().getId(),
			RoomEventType.VENUE_CANDIDATES_CHANGED));
		return buildResponse(me);
	}

	/**
	 * 투표 현황을 만든다. 쿼리는 멤버·후보·표 세 번이고, 후보·멤버 수와 상관없이 늘지 않는다.
	 * 집계·이름 목록에는 지금 참석 중인 멤버의 표만 넣는다 (나간 멤버, 불참 멤버 제외).
	 */
	private VenueCandidatesResponse buildResponse(RoomMember me) {
		Room room = me.getRoom();
		List<RoomMember> voters = roomMemberRepository.findActiveMembersWithUser(room).stream()
			.filter(RoomMember::isAttending)
			.sorted(VoteRules.MEMBER_ORDER)
			.toList();
		Set<Long> voterIds = voters.stream().map(RoomMember::getId).collect(Collectors.toSet());
		// 후보 ID → 표를 준 멤버 ID. 지금 투표할 수 있는 멤버의 표만 남긴다
		Map<Long, Set<Long>> votesByCandidate = venueVoteRepository.findIdsByRoom(room).stream()
			.filter(id -> voterIds.contains(id.getRoomMemberId()))
			.collect(Collectors.groupingBy(VenueVoteId::getVenueCandidateId,
				Collectors.mapping(VenueVoteId::getRoomMemberId, Collectors.toSet())));

		List<VenueCandidateResponse> candidates = venueCandidateRepository.findByRoom(room).stream()
			.map(candidate -> toResponse(candidate, me, voters,
				votesByCandidate.getOrDefault(candidate.getId(), Set.of())))
			.sorted(CANDIDATE_ORDER)
			.toList();
		boolean open = VoteRules.isOpen(room);
		return new VenueCandidatesResponse(!open, open && VoteRules.canAddCandidates(me), open && me.isAttending(),
			voters.size(), candidates);
	}

	private static VenueCandidateResponse toResponse(VenueCandidate candidate, RoomMember me, List<RoomMember> voters,
		Set<Long> votedMemberIds) {
		boolean confirmed = isConfirmed(me.getRoom(), candidate);
		Restaurant restaurant = candidate.getRestaurant();
		List<VoterResponse> votedBy = voters.stream()
			.filter(member -> votedMemberIds.contains(member.getId()))
			.map(member -> VoterResponse.of(member, me.getId()))
			.toList();
		return new VenueCandidateResponse(
			candidate.getId(),
			restaurant == null ? null : restaurant.getId(),
			candidate.getName(),
			candidate.getCategory(),
			restaurant == null ? null : restaurant.getRoadAddress(),
			StationSummaryResponse.of(candidate.getStation()),
			candidate.getPricePerPerson(),
			candidate.getMapUrl(),
			VoterResponse.of(candidate.getAddedBy(), me.getId()),
			candidate.getCreatedAt(),
			votedBy.size(),
			votedBy,
			votedMemberIds.contains(me.getId()),
			VoteRules.isOpen(me.getRoom()) && canDelete(me, candidate),
			confirmed);
	}

	/** 삭제 권한: 방장은 전부, 번개는 내가 올린 후보만 (공식 회식의 참석자는 지울 수 없다) */
	private static boolean canDelete(RoomMember me, VenueCandidate candidate) {
		return me.isHost() || (me.getRoom().getType() == RoomType.FLASH && isAddedBy(candidate, me));
	}

	/** 올린 사람은 ID만 비교한다 (프록시를 초기화하지 않는다) */
	private static boolean isAddedBy(VenueCandidate candidate, RoomMember member) {
		return candidate.getAddedBy().getId().equals(member.getId());
	}

	/** 이 회식의 (삭제하지 않은) 장소 후보. 다른 회식의 후보 ID면 없는 후보로 본다 */
	private VenueCandidate findCandidate(Room room, Long candidateId) {
		return venueCandidateRepository.findById(candidateId)
			.filter(candidate -> candidate.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.VENUE_CANDIDATE_NOT_FOUND));
	}

	/** 확정된 장소인지. 확정 후보는 ID만 비교하므로 프록시를 초기화하지 않는다 */
	private static boolean isConfirmed(Room room, VenueCandidate candidate) {
		VenueCandidate confirmed = room.getConfirmedVenue();
		return confirmed != null && confirmed.getId().equals(candidate.getId());
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
