package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.restaurant.service.RestaurantService;
import com.hoesikday.backend.transit.check.CheckPoint.Role;
import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.transit.service.SubwayGraph;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 경로 하나의 이동 시간을 두 방식으로 추정한다. 둘 다 "출발지 → 가까운 역 걷기 + 지하철 + 역 → 도착지 걷기"다.
 * <ul>
 *   <li>그래프(가): 지하철은 서비스의 {@link SubwayGraph}(일반열차 기준 최단 시간)에 대기 시간을 한 번 더한다</li>
 *   <li>시각표(가′): 지하철은 {@link TimetableTravel}로 실제 열차 시각을 따라 계산한다 (대기·급행 포함)</li>
 * </ul>
 * 역은 서비스와 같은 방법으로 정한다: 후보 가게는 {@link RestaurantService#STATION_MAX_METERS} 안의 가장 가까운 역,
 * 회사·집은 {@link #HOME_OFFICE_STATION_MAX_METERS} 안의 가장 가까운 역. 계산은 같은 이름·지역 묶음의 대표 역으로 한다.
 * 걷는 시간은 직선거리 × 우회 비율 ÷ 걷는 속도이고, 가장 가까운 역(호선별 좌표)까지로 잰다.
 * 걷기가 지하철보다 빠르면 걷는다고 본다.
 */
@Slf4j
@Component
@Profile(TravelCheckRunner.PROFILE)
class TravelEstimator {

	/** 회사·집의 근처역 거리 (StationService.NEAREST_MAX_METERS와 같다) */
	static final double HOME_OFFICE_STATION_MAX_METERS = 10_000;

	private static final String STATIONS_SQL = "SELECT id, name, region FROM subway_stations";
	private static final String CONNECTIONS_SQL = """
		SELECT day_type, trip, from_station_id, departure_seconds, to_station_id, arrival_seconds
		  FROM train_connections
		""";

	private final SubwayStationRepository subwayStationRepository;
	private final StationService stationService;
	private final SubwayGraph subwayGraph;
	private final JdbcTemplate jdbcTemplate;
	private final TravelCheckProperties properties;
	private final int transferSeconds;

	private TimetableTravel timetable;

	TravelEstimator(SubwayStationRepository subwayStationRepository, StationService stationService,
		SubwayGraph subwayGraph, JdbcTemplate jdbcTemplate, TravelCheckProperties properties,
		@Value("${subway.transfer-minutes:4}") int transferMinutes) {
		this.subwayStationRepository = subwayStationRepository;
		this.stationService = stationService;
		this.subwayGraph = subwayGraph;
		this.jdbcTemplate = jdbcTemplate;
		this.properties = properties;
		this.transferSeconds = transferMinutes * 60;
	}

	/**
	 * 지하철 그래프와 시각표를 읽는다. 서비스는 서버가 다 뜬 뒤(ApplicationReadyEvent) 읽는데, 이 검증은 그보다 먼저
	 * (ApplicationRunner) 돌아서 직접 불러야 한다
	 */
	void load() {
		subwayGraph.reload();
		List<TimetableTravel.Station> stations = new ArrayList<>();
		jdbcTemplate.query(STATIONS_SQL, rs -> {
			stations.add(new TimetableTravel.Station(rs.getLong("id"),
				rs.getString("name") + "|" + rs.getString("region")));
		});
		Map<DayType, List<long[]>> connections = new EnumMap<>(DayType.class);
		jdbcTemplate.query(CONNECTIONS_SQL, rs -> {
			connections.computeIfAbsent(DayType.valueOf(rs.getString("day_type")), type -> new ArrayList<>())
				.add(new long[] {rs.getLong("trip"), rs.getLong("from_station_id"), rs.getLong("departure_seconds"),
					rs.getLong("to_station_id"), rs.getLong("arrival_seconds")});
		});
		timetable = new TimetableTravel(stations, connections, transferSeconds);
		log.info("시각표를 읽었습니다: 평일 연결 {}개, 휴일 연결 {}개",
			connections.getOrDefault(DayType.WEEKDAY, List.of()).size(),
			connections.getOrDefault(DayType.HOLIDAY, List.of()).size());
	}

	/**
	 * @param departure 출발지를 떠나는 시각 (운행일 0시부터 초)
	 */
	Estimate estimate(CheckRoute route, int departure, DayType dayType) {
		Optional<SubwayStation> fromStation = nearestStation(route.from());
		Optional<SubwayStation> toStation = nearestStation(route.to());
		double directWalk = walkMinutes(route.from().latitude(), route.from().longitude(),
			route.to().latitude(), route.to().longitude());
		if (fromStation.isEmpty() || toStation.isEmpty()) {
			return Estimate.noStation(directWalk);
		}

		double walkFrom = walkMinutes(route.from(), fromStation.get());
		double walkTo = walkMinutes(route.to(), toStation.get());
		long fromId = stationService.representativeOf(fromStation.get()).getId();
		long toId = stationService.representativeOf(toStation.get()).getId();

		OptionalDouble graphRide = subwayGraph.from(fromId).minutes(toId);
		boolean sameStation = graphRide.isPresent() && graphRide.getAsDouble() == 0;
		double wait = sameStation ? 0 : properties.waitMinutes();
		OptionalDouble graphTotal = graphRide.isPresent()
			? OptionalDouble.of(Math.min(walkFrom + wait + graphRide.getAsDouble() + walkTo, directWalk))
			: OptionalDouble.empty();

		int stationArrival = departure + (int) Math.round(walkFrom * 60);
		TimetableTravel.Average timetableRide = timetable.averageMinutes(fromId, toId, dayType, stationArrival,
			properties.windowMinutes());
		OptionalDouble timetableTotal = timetableRide.minutes().isPresent()
			? OptionalDouble.of(Math.min(walkFrom + timetableRide.minutes().getAsDouble() + walkTo, directWalk))
			: OptionalDouble.empty();

		return new Estimate(fromStation.get().getName(), toStation.get().getName(), walkFrom, walkTo, wait,
			graphRide, graphTotal, timetableRide.minutes(), timetableRide.count(), timetableTotal, directWalk);
	}

	private Optional<SubwayStation> nearestStation(CheckPoint point) {
		double maxMeters = point.role() == Role.VENUE
			? RestaurantService.STATION_MAX_METERS
			: HOME_OFFICE_STATION_MAX_METERS;
		return subwayStationRepository.findNearest(point.latitude(), point.longitude(), maxMeters);
	}

	private double walkMinutes(CheckPoint point, SubwayStation station) {
		return walkMinutes(point.latitude(), point.longitude(),
			GeoPoints.latitude(station.getLocation()), GeoPoints.longitude(station.getLocation()));
	}

	private double walkMinutes(double lat1, double lng1, double lat2, double lng2) {
		return GeoPoints.distanceMeters(lat1, lng1, lat2, lng2) * properties.walkDetour()
			/ properties.walkMetersPerMinute();
	}

	/**
	 * 한 경로의 추정 (분)
	 *
	 * @param waitMinutes    그래프 계산에 더한 대기 시간
	 * @param graphRide      그래프 지하철 시간 (대기 제외)
	 * @param graphTotal     그래프 방식 전체 (걷기 + 대기 + 지하철, 걷기가 빠르면 걷기)
	 * @param timetableRide  시각표 지하철 시간 (대기 포함, 평균)
	 * @param timetableRuns  시각표 평균에 들어간 출발 수
	 * @param timetableTotal 시각표 방식 전체
	 * @param directWalk     출발지에서 도착지까지 걸어가는 시간
	 */
	record Estimate(String fromStation, String toStation, double walkFrom, double walkTo, double waitMinutes,
		OptionalDouble graphRide, OptionalDouble graphTotal, OptionalDouble timetableRide, int timetableRuns,
		OptionalDouble timetableTotal, double directWalk) {

		static Estimate noStation(double directWalk) {
			return new Estimate(null, null, 0, 0, 0, OptionalDouble.empty(), OptionalDouble.empty(),
				OptionalDouble.empty(), 0, OptionalDouble.empty(), directWalk);
		}
	}
}
