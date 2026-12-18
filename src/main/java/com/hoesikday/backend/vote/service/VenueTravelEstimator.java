package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.holiday.repository.HolidayRepository;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.service.LastTrainCalculator;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.transit.service.SubwayGraph;
import com.hoesikday.backend.transit.service.SubwayGraph.Reach;
import com.hoesikday.backend.transit.service.TaxiFare;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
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
 * 장소 후보별 이동 시간의 우리 추정치와 내 막차·택시비를 계산하고, 카카오로 다시 계산할 때 쓸 좌표를 DB에서 읽는다.
 * <p>
 * 추정치는 역 사이 지하철 시간만 계산한 값이다 (도보·배차 간격·대기 시간 제외). 다익스트라 횟수는 후보 수와 상관없이
 * 내 출발 회사 1번 + 귀가를 계산할 참석자 수만큼이다: 한 출발점에서 한 번 계산하면 모든 후보 역까지의 시간이 나온다.
 * 카카오로 계산하지 못할 때(확정 후, 오늘 한도 초과, 카카오 장애) 이 값을 그대로 보여준다.
 * <p>
 * 막차는 실제 열차 시각표로 내 집 하나에 대해 한 번 계산한다 ({@link LastTrainCalculator}). 택시비는 좌표로 계산한다.
 * 좌표는 엔티티의 Point가 아니라 숫자({@link LatLng})로 복사해 돌려준다: 카카오는 이 트랜잭션이 끝난 뒤에 부른다
 * (카카오 응답을 기다리는 동안 DB 연결을 잡고 있지 않게).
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

	/**
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 */
	public TravelPlan plan(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		// 확정되면(완료 포함) 더 고를 일이 없어 카카오 한도를 쓰지 않는다. 확정 장소의 실제 경로는 확정 탭 가는 길에서 본다
		boolean kakaoAllowed = !room.isConfirmed();
		List<VenueCandidate> candidates = venueCandidateRepository.findByRoom(room).stream()
			.sorted(Comparator.comparing(VenueCandidate::getId))
			.toList();
		if (candidates.isEmpty()) {
			return new TravelPlan(kakaoAllowed, null, null, List.of(), List.of());
		}

		// 회사 → 장소는 내 출발 회사 기준이다 (멤버마다 이 회식에서 출발하는 회사가 다를 수 있다)
		Optional<Reach> fromOffice = stationService.nearestStationId(me.departureOfficeLocation())
			.map(subwayGraph::from);
		Optional<Long> myHomeStationId = stationService.homeStationId(me.getUser());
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
		LocalTime endTime = room.endTime();
		// 귀가 평균·최장: 지금 참석 중인 멤버 (나간 멤버·불참 멤버 제외). 나는 이미 계산했으면 다시 계산하지 않는다
		List<Reach> commutes = new ArrayList<>();
		// 카카오용: 참석 중인 멤버의 집 좌표 (같은 좌표인 사람도 한 명씩 평균에 들어간다)
		List<LatLng> attendingHomes = new ArrayList<>();
		for (RoomMember member : roomMemberRepository.findActiveMembersWithUser(room)) {
			if (!member.isAttending()) {
				continue;
			}
			Optional<Reach> commute = member.getId().equals(me.getId())
				? myCommute
				: stationService.homeStationId(member.getUser()).map(subwayGraph::to);
			commute.ifPresent(commutes::add);
			Optional.ofNullable(homeLocation(member.getUser())).map(LatLng::of).ifPresent(attendingHomes::add);
		}

		List<TravelPlan.Candidate> planned = candidates.stream()
			.map(candidate -> new TravelPlan.Candidate(
				toResponse(candidate, fromOffice, myCommute, commutes, myLastTrains,
					taxiFare(candidate, myHome, endTime)),
				Optional.ofNullable(venueLocation(candidate)).map(LatLng::of).orElse(null)))
			.toList();
		return new TravelPlan(kakaoAllowed,
			Optional.ofNullable(me.departureOfficeLocation()).map(LatLng::of).orElse(null),
			Optional.ofNullable(myHome).map(LatLng::of).orElse(null),
			attendingHomes, planned);
	}

	private static VenueTravelTimeResponse toResponse(VenueCandidate candidate, Optional<Reach> fromOffice,
		Optional<Reach> myCommute, List<Reach> commutes, Map<Long, Integer> myLastTrains, Integer myTaxiFare) {
		SubwayStation station = candidate.getStation();
		if (station == null) {
			// 가까운 역이 없는 음식점 후보: 지하철로 계산할 수 없다
			return new VenueTravelTimeResponse(candidate.getId(), null, null, null, null, 0, null, myTaxiFare);
		}
		// 역은 ID만 쓴다 (프록시를 초기화하지 않는다)
		long stationId = station.getId();
		List<Double> commuteMinutes = commutes.stream()
			.map(reach -> reach.minutes(stationId))
			.filter(OptionalDouble::isPresent)
			.map(OptionalDouble::getAsDouble)
			.toList();
		// 평균·최장은 반올림하기 전 값으로 계산한다
		OptionalDouble average = commuteMinutes.stream().mapToDouble(Double::doubleValue).average();
		OptionalDouble longest = commuteMinutes.stream().mapToDouble(Double::doubleValue).max();
		return new VenueTravelTimeResponse(
			candidate.getId(),
			fromOffice.map(reach -> round(reach.minutes(stationId))).orElse(null),
			myCommute.map(reach -> round(reach.minutes(stationId))).orElse(null),
			round(average),
			round(longest),
			commuteMinutes.size(),
			clock(myLastTrains.get(stationId)),
			myTaxiFare);
	}

	/** 시각표 요일 구분: 확정 날짜가 토·일·공휴일이면 휴일, 평일이거나 확정 전이면 평일 */
	private DayType dayType(LocalDate date) {
		if (date == null) {
			return DayType.WEEKDAY;
		}
		boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
		return weekend || holidayRepository.existsById(date) ? DayType.HOLIDAY : DayType.WEEKDAY;
	}

	/** 장소 → 내 집 택시비. 장소 좌표는 검색한 가게면 가게 좌표, 직접 입력이면 고른 역 좌표다 */
	private static Integer taxiFare(VenueCandidate candidate, Point home, LocalTime boarding) {
		Point venue = venueLocation(candidate);
		if (home == null || venue == null) {
			return null;
		}
		return TaxiFare.estimate(venue, home, boarding);
	}

	/** 장소 좌표: 검색한 가게면 가게 좌표, 직접 입력이면 고른 역 좌표 (가는 길과 같다) */
	private static Point venueLocation(VenueCandidate candidate) {
		if (candidate.getRestaurant() != null && candidate.getRestaurant().getLocation() != null) {
			return candidate.getRestaurant().getLocation();
		}
		return Optional.ofNullable(candidate.getStation()).map(SubwayStation::getLocation).orElse(null);
	}

	/** 집 좌표: 근처역으로 등록했으면 그 역 좌표, 주소로 등록했으면 주소 좌표 */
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
