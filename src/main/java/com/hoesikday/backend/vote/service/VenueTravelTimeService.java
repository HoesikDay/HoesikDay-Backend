package com.hoesikday.backend.vote.service;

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
import com.hoesikday.backend.transit.service.TaxiFare;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import com.hoesikday.backend.vote.dto.VenueTravelTimesResponse;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장소 후보별 이동 시간 (장소 탭의 회사에서 / 내 귀가 / 귀가 평균 / 최장)과 내 막차·택시비.
 * <p>
 * 역 사이 지하철 시간만 계산한 추정치다 (도보·배차 간격·대기 시간 제외). 다익스트라 횟수는 후보 수와 상관없이
 * 회사 1번 + 귀가를 계산할 참석자 수만큼이다: 한 출발점에서 한 번 계산하면 모든 후보 역까지의 시간이 나온다.
 * <p>
 * 다른 참석자의 개별 귀가 시간과 이름은 주지 않는다 (사는 곳을 짐작할 수 없게, 집 주소는 본인만 본다는 결정과 같은 이유).
 * 막차는 실제 열차 시각표로 내 집 하나에 대해 한 번 계산한다 ({@link LastTrainCalculator}). 택시비는 좌표로 계산한다.
 * 요청마다 동기로 계산한다: Redis·Kafka를 붙이기 전의 응답 시간 기준값이다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VenueTravelTimeService {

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
	public VenueTravelTimesResponse getTravelTimes(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		List<VenueCandidate> candidates = venueCandidateRepository.findByRoom(room).stream()
			.sorted(Comparator.comparing(VenueCandidate::getId))
			.toList();
		if (candidates.isEmpty()) {
			return new VenueTravelTimesResponse(List.of());
		}

		Optional<Reach> fromOffice = nearestStationId(room.getOfficeLocation()).map(subwayGraph::from);
		Optional<Long> myHomeStationId = homeStationId(me.getUser());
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
		for (RoomMember member : roomMemberRepository.findActiveMembersWithUser(room)) {
			if (!member.isAttending()) {
				continue;
			}
			Optional<Reach> commute = member.getId().equals(me.getId())
				? myCommute
				: homeStationId(member.getUser()).map(subwayGraph::to);
			commute.ifPresent(commutes::add);
		}

		return new VenueTravelTimesResponse(candidates.stream()
			.map(candidate -> toResponse(candidate, fromOffice, myCommute, commutes, myLastTrains,
				taxiFare(candidate, myHome, endTime)))
			.toList());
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
		Point venue = candidate.getRestaurant() != null
			? candidate.getRestaurant().getLocation()
			: Optional.ofNullable(candidate.getStation()).map(SubwayStation::getLocation).orElse(null);
		if (home == null || venue == null) {
			return null;
		}
		return TaxiFare.estimate(venue, home, boarding);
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

	/** 집 역: 근처역으로 등록했으면 그 역, 주소로 등록했으면 그 좌표의 가장 가까운 역 (내 정보의 homeNearestStation과 같다) */
	private Optional<Long> homeStationId(User user) {
		if (user.getHomeType() == HomeType.STA) {
			return Optional.ofNullable(user.getHomeStation()).map(SubwayStation::getId);
		}
		return nearestStationId(user.getHomeLocation());
	}

	private Optional<Long> nearestStationId(Point location) {
		if (location == null) {
			return Optional.empty();
		}
		return stationService.findNearest(location).map(SubwayStation::getId);
	}

	private static Integer round(OptionalDouble minutes) {
		return minutes.isPresent() ? (int) Math.round(minutes.getAsDouble()) : null;
	}
}
