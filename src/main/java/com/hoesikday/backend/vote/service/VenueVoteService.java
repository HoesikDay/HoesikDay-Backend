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

/** 장소 후보와 투표 (한 사람이 여러 후보에 투표 가능) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VenueVoteService {

	/** 표 많은 순 → 먼저 올린 순 */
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

	public VenueCandidatesResponse getCandidates(Long userId, Long roomId) {
		return buildResponse(roomAccess.activeMember(roomId, userId));
	}

	/** 공식 회식은 방장만, 번개는 참여자 전원 가능 */
	@Transactional
	public VenueCandidatesResponse addCandidate(Long userId, Long roomId, AddVenueCandidateRequest request) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VoteRules.requireCanAddCandidates(me);
		VoteRules.requireOpen(me.getRoom());
		VenueCandidate candidate = request.fromSearch() ? fromSearch(me, request) : manual(me, request);
		try {
			// 같은 가게를 동시에 올리면 부분 유니크 인덱스(schema.sql)가 막고 409로 응답
			venueCandidateRepository.saveAndFlush(candidate);
		} catch (DataIntegrityViolationException e) {
			throw new VoteException(VoteErrorCode.DUPLICATE_VENUE);
		}
		return changed(me);
	}

	/**
	 * soft delete, 방장은 모든 후보, 번개의 참여자는 본인이 올린 후보만 가능.
	 * 목록에서 빠지면 집계에도 나오지 않아 받은 표는 유지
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

	/** 이미 투표했으면 유지 */
	@Transactional
	public VenueCandidatesResponse vote(Long userId, Long roomId, Long candidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VenueCandidate candidate = findCandidate(me.getRoom(), candidateId);
		VoteRules.requireOpen(me.getRoom());
		VoteRules.requireAttending(me);
		venueVoteRepository.insertIfAbsent(candidate.getId(), me.getId(), LocalDateTime.now(clock));
		return changed(me);
	}

	/** 투표하지 않았어도 성공 */
	@Transactional
	public VenueCandidatesResponse cancelVote(Long userId, Long roomId, Long candidateId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		VenueCandidate candidate = findCandidate(me.getRoom(), candidateId);
		VoteRules.requireOpen(me.getRoom());
		VoteRules.requireAttending(me);
		venueVoteRepository.deleteVote(candidate, me);
		return changed(me);
	}

	/** 이름·종류는 음식점 값을 복사하고, 가까운 역은 올릴 때 계산해 저장 */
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

	/** 이름·가까운 역·종류 모두 필수, 역은 대표 역(역 검색의 stationId)으로 저장 */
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

	/** 커밋 뒤 회식방 구독자에게 변경을 알리고 응답 생성 */
	private VenueCandidatesResponse changed(RoomMember me) {
		eventPublisher.publishEvent(RoomChangedEvent.of(me.getRoom().getId(),
			RoomEventType.VENUE_CANDIDATES_CHANGED));
		return buildResponse(me);
	}

	/** 쿼리는 멤버·후보·표 3번으로 고정, 지금 참석 중인 멤버의 표만 집계 */
	private VenueCandidatesResponse buildResponse(RoomMember me) {
		Room room = me.getRoom();
		List<RoomMember> voters = roomMemberRepository.findActiveMembersWithUser(room).stream()
			.filter(RoomMember::isAttending)
			.sorted(RoomMember.DISPLAY_ORDER)
			.toList();
		Set<Long> voterIds = voters.stream().map(RoomMember::getId).collect(Collectors.toSet());
		// 후보 ID → 투표한 멤버 ID, 지금 참석 중인 멤버만 포함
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
		return new VenueCandidatesResponse(!open, VoteRules.canAddCandidatesNow(me), open && me.isAttending(),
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

	/** 방장은 전부, 번개의 참여자는 본인이 올린 후보만 삭제 가능 */
	private static boolean canDelete(RoomMember me, VenueCandidate candidate) {
		return me.isHost() || (me.getRoom().getType() == RoomType.FLASH && isAddedBy(candidate, me));
	}

	/** ID만 비교해 프록시 초기화 없음 */
	private static boolean isAddedBy(VenueCandidate candidate, RoomMember member) {
		return candidate.getAddedBy().getId().equals(member.getId());
	}

	/** 다른 회식의 후보 ID면 없는 후보로 처리 */
	private VenueCandidate findCandidate(Room room, Long candidateId) {
		return venueCandidateRepository.findById(candidateId)
			.filter(candidate -> candidate.getRoom().getId().equals(room.getId()))
			.orElseThrow(() -> new VoteException(VoteErrorCode.VENUE_CANDIDATE_NOT_FOUND));
	}

	/** ID만 비교해 프록시 초기화 없음 (추가 쿼리 방지) */
	private static boolean isConfirmed(Room room, VenueCandidate candidate) {
		VenueCandidate confirmed = room.getConfirmedVenue();
		return confirmed != null && confirmed.getId().equals(candidate.getId());
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
