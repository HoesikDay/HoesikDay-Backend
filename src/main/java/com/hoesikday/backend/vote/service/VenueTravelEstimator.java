package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.holiday.repository.HolidayRepository;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.service.LastTrainCalculator;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.transit.service.SubwayGraph;
import com.hoesikday.backend.transit.service.SubwayGraph.Reach;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이동 시간 추정(역 사이 지하철 시간만)과 내 막차를 계산하고, 카카오 계산용 좌표를 함께 조회.
 * 출발점마다 다익스트라를 한 번만 실행해, 계산 횟수는 후보 수와 무관.
 * 카카오를 기다리는 동안 DB 연결을 잡지 않도록, 좌표는 LatLng로 복사해 트랜잭션 밖으로 전달
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VenueTravelEstimator {

	private final RoomAccess roomAccess;
	private final RoomMemberRepository roomMemberRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final StationService stationService;
	private final SubwayGraph subwayGraph;
	private final LastTrainCalculator lastTrainCalculator;
	private final HolidayRepository holidayRepository;

	public TravelPlan plan(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		// 확정된 회식은 더 고를 일이 없어 카카오 한도 절약
		boolean kakaoAllowed = !room.isConfirmed();
		List<VenueCandidate> candidates = venueCandidateRepository.findByRoom(room).stream()
			.sorted(Comparator.comparing(VenueCandidate::getId))
			.toList();
		if (candidates.isEmpty()) {
			return new TravelPlan(kakaoAllowed, null, null, List.of(), List.of());
		}

		// 내 집 역도 여기서 함께 조회되므로 homeLocation보다 먼저 실행
		List<RoomMember> members = roomMemberRepository.findActiveMembersWithHome(room);
		Map<Long, Long> homeStationIds = stationService.homeStationIds(members.stream().map(RoomMember::getUser).toList());
		// 회사는 멤버마다 다를 수 있어 내 출발 회사 기준
		Optional<Reach> fromOffice = stationService.nearestStationId(me.departureOfficeLocation())
			.map(subwayGraph::from);
		Optional<Long> myHomeStationId = Optional.ofNullable(homeStationIds.get(me.getUser().getId()));
		Optional<Reach> myCommute = myHomeStationId.map(subwayGraph::to);
		List<Long> candidateStationIds = candidates.stream()
			.map(VenueCandidate::getStation)
			.filter(Objects::nonNull)
			.map(SubwayStation::getId)
			.toList();
		DayType dayType = dayType(room.confirmedDate());
		Map<Long, Integer> myLastTrains = myHomeStationId
			.map(home -> lastTrainCalculator.lastDepartures(home, dayType, candidateStationIds))
			.orElse(Map.of());
		Point myHome = homeLocation(me.getUser());
		// 귀가 평균·최장은 참석 중인 멤버 기준, 이미 계산한 내 귀가는 재사용
		List<Reach> commutes = new ArrayList<>();
		// 카카오용 집 좌표 (같은 좌표인 사람도 한 명씩 평균에 포함)
		List<LatLng> attendingHomes = new ArrayList<>();
		for (RoomMember member : members) {
			if (!member.isAttending()) {
				continue;
			}
			Optional<Reach> commute = member.getId().equals(me.getId())
				? myCommute
				: Optional.ofNullable(homeStationIds.get(member.getUser().getId())).map(subwayGraph::to);
			commute.ifPresent(commutes::add);
			Optional.ofNullable(homeLocation(member.getUser())).map(LatLng::of).ifPresent(attendingHomes::add);
		}

		List<TravelPlan.Candidate> planned = candidates.stream()
			.map(candidate -> new TravelPlan.Candidate(
				toResponse(candidate, fromOffice, myCommute, commutes, myLastTrains),
				Optional.ofNullable(venueLocation(candidate)).map(LatLng::of).orElse(null)))
			.toList();
		return new TravelPlan(kakaoAllowed,
			Optional.ofNullable(me.departureOfficeLocation()).map(LatLng::of).orElse(null),
			Optional.ofNullable(myHome).map(LatLng::of).orElse(null),
			attendingHomes, planned);
	}

	private static VenueTravelTimeResponse toResponse(VenueCandidate candidate, Optional<Reach> fromOffice,
		Optional<Reach> myCommute, List<Reach> commutes, Map<Long, Integer> myLastTrains) {
		SubwayStation station = candidate.getStation();
		if (station == null) {
			// 가까운 역이 없는 후보는 지하철로 계산 불가
			return new VenueTravelTimeResponse(candidate.getId(), null, null, null, null, 0, null);
		}
		// ID만 사용해 프록시 초기화 없음
		long stationId = station.getId();
		List<Double> commuteMinutes = commutes.stream()
			.map(reach -> reach.minutes(stationId))
			.filter(OptionalDouble::isPresent)
			.map(OptionalDouble::getAsDouble)
			.toList();
		// 평균·최장은 반올림 전 값으로 계산
		OptionalDouble average = commuteMinutes.stream().mapToDouble(Double::doubleValue).average();
		OptionalDouble longest = commuteMinutes.stream().mapToDouble(Double::doubleValue).max();
		return new VenueTravelTimeResponse(
			candidate.getId(),
			fromOffice.map(reach -> round(reach.minutes(stationId))).orElse(null),
			myCommute.map(reach -> round(reach.minutes(stationId))).orElse(null),
			round(average),
			round(longest),
			commuteMinutes.size(),
			clock(myLastTrains.get(stationId)));
	}

	/** 확정 날짜가 토·일·공휴일이면 휴일, 평일이거나 확정 전이면 평일 */
	private DayType dayType(LocalDate date) {
		if (date == null) {
			return DayType.WEEKDAY;
		}
		boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
		return weekend || holidayRepository.existsById(date) ? DayType.HOLIDAY : DayType.WEEKDAY;
	}

	/** 검색한 가게는 가게 좌표, 직접 입력은 고른 역 좌표 */
	private static Point venueLocation(VenueCandidate candidate) {
		if (candidate.getRestaurant() != null && candidate.getRestaurant().getLocation() != null) {
			return candidate.getRestaurant().getLocation();
		}
		return Optional.ofNullable(candidate.getStation()).map(SubwayStation::getLocation).orElse(null);
	}

	/** 근처역으로 등록했으면 역 좌표, 주소로 등록했으면 주소 좌표 */
	private static Point homeLocation(User user) {
		if (user.getHomeType() == HomeType.STA) {
			return Optional.ofNullable(user.getHomeStation()).map(SubwayStation::getLocation).orElse(null);
		}
		return user.getHomeLocation();
	}

	/** 운행일 기준 초 → "HH:mm" (자정을 넘긴 시각은 00시부터) */
	private static String clock(Integer seconds) {
		if (seconds == null) {
			return null;
		}
		return String.format("%02d:%02d", seconds / 3600 % 24, seconds % 3600 / 60);
	}

	private static Integer round(OptionalDouble minutes) {
		return minutes.isPresent() ? (int) Math.round(minutes.getAsDouble()) : null;
	}
}
