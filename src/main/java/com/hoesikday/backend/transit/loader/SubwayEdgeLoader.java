package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.entity.EdgeKind;
import com.hoesikday.backend.transit.kric.KricClient;
import com.hoesikday.backend.transit.kric.KricRouteStation;
import com.hoesikday.backend.transit.kric.KricStop;
import com.hoesikday.backend.transit.loader.KricStationMatcher.StationRow;
import com.hoesikday.backend.transit.loader.KricTimetableStore.LineTimetable;
import com.hoesikday.backend.transit.loader.KricTimetableStore.StationTimetable;
import com.hoesikday.backend.transit.loader.RideEdgeBuilder.RideEdge;
import com.hoesikday.backend.transit.loader.RideEdgeBuilder.TrainStop;
import com.hoesikday.backend.transit.loader.TrainConnectionBuilder.Connection;
import com.hoesikday.backend.transit.loader.TrainConnectionBuilder.StationPair;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.EnumMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * KRIC 시각표로 subway_edges(이동 구간 + 환승)와 train_connections(열차 연결) 재생성.
 * load-subway-edges profile 전용, 역(subway_stations)을 먼저 적재해야 함.
 * 두 테이블을 참조하는 데이터가 없어, 한 트랜잭션에서 전부 지우고 다시 저장
 */
@Slf4j
@Component
@Profile(SubwayEdgeLoader.PROFILE)
@EnableConfigurationProperties(SubwayEdgeLoadProperties.class)
public class SubwayEdgeLoader implements ApplicationRunner {

	static final String PROFILE = "load-subway-edges";

	/** 동시 실행을 막는 PostgreSQL advisory lock 키 (이 적재 전용 임의의 값) */
	static final long LOAD_LOCK_KEY = 0x5355_4257_4159L;

	/** 역 사이가 10분을 넘는 곳은 드물어, 데이터 이상 확인용으로 경고 기록 */
	private static final BigDecimal SUSPICIOUS_MINUTES = BigDecimal.TEN;

	private static final String STATIONS_SQL = """
		SELECT id, name, line, region, ST_Y(location::geometry) AS latitude, ST_X(location::geometry) AS longitude
		  FROM subway_stations
		""";
	private static final String INSERT_SQL =
		"INSERT INTO subway_edges (from_station_id, to_station_id, kind, minutes) VALUES (?, ?, ?, ?)";
	private static final String INSERT_CONNECTION_SQL = """
		INSERT INTO train_connections (day_type, trip, from_station_id, departure_seconds, to_station_id, arrival_seconds)
		VALUES (?, ?, ?, ?, ?, ?)
		""";
	/** 열차 연결은 수십만 줄이라 나눠서 저장 */
	private static final int CONNECTION_BATCH_SIZE = 5_000;

	private final JdbcTemplate jdbcTemplate;
	private final TransactionTemplate transactionTemplate;
	private final SubwayEdgeLoadProperties properties;
	private final KricTimetableStore store;

	public SubwayEdgeLoader(JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate,
		SubwayEdgeLoadProperties properties, KricClient kricClient, JsonMapper jsonMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.transactionTemplate = transactionTemplate;
		this.properties = properties;
		this.store = new KricTimetableStore(kricClient, jsonMapper, Path.of(properties.dataDir()).toAbsolutePath());
	}

	@Override
	public void run(ApplicationArguments args) {
		long startedAt = System.nanoTime();
		List<StationRow> stations = new ArrayList<>();
		Map<Long, LatLng> coordinates = new HashMap<>();
		jdbcTemplate.query(STATIONS_SQL, rs -> {
			long id = rs.getLong("id");
			stations.add(new StationRow(id, rs.getString("name"), rs.getString("line"), rs.getString("region")));
			coordinates.put(id, new LatLng(rs.getDouble("latitude"), rs.getDouble("longitude")));
		});
		if (stations.isEmpty()) {
			throw new IllegalStateException("지하철역이 없습니다. 역을 먼저 적재하세요 (load-stations profile).");
		}

		log.info("지하철 구간 적재 시작: 시각표 폴더 {}", Path.of(properties.dataDir()).toAbsolutePath());
		Map<String, LineTimetable> timetables = new TreeMap<>();
		Map<String, LineTimetable> holidayTimetables = new TreeMap<>();
		for (String lineCode : new TreeMap<>(KricStationMatcher.LINES).keySet()) {
			LineTimetable weekday = store.load(lineCode, DayType.WEEKDAY, properties.refresh());
			LineTimetable holiday = store.load(lineCode, DayType.HOLIDAY, properties.refresh());
			timetables.put(lineCode, weekday);
			// 휴일 시각표가 없는 노선(2호선)은 휴일에도 평일 시각표 사용
			holidayTimetables.put(lineCode, holiday.hasNoStops() ? weekday : holiday);
		}

		// 모르는 역이 있으면 DB를 바꾸기 전에 중단하도록 모든 노선의 역을 먼저 연결
		KricStationMatcher matcher = new KricStationMatcher(stations);
		Map<KricRouteStation, Long> stationIds = matcher.matchAll(Stream.concat(timetables.values().stream(),
				holidayTimetables.values().stream())
			.flatMap(timetable -> timetable.stations().stream())
			.map(StationTimetable::station)
			.toList());

		Map<String, RideEdgeBuilder.Result> ridesByLine = new LinkedHashMap<>();
		Map<String, List<RideEdge>> estimatedByLine = new LinkedHashMap<>();
		timetables.forEach((lineCode, timetable) -> {
			String line = KricStationMatcher.lineName(lineCode);
			RideEdgeBuilder.Result result = RideEdgeBuilder.build(trainStops(timetable, stationIds));
			ridesByLine.put(line, result);
			estimatedByLine.put(line, EstimatedRideEdges.estimate(line, result.edges(), idsByName(stations, line),
				coordinates));
		});
		List<Edge> edges = new ArrayList<>();
		Stream.concat(ridesByLine.values().stream().map(RideEdgeBuilder.Result::edges), estimatedByLine.values().stream())
			.forEach(rides -> rides.forEach(ride ->
				edges.add(new Edge(ride.fromStationId(), ride.toStationId(), EdgeKind.RIDE, ride.minutes()))));
		List<Edge> transfers = transfers(stations, properties.transferMinutes());
		edges.addAll(transfers);

		Map<DayType, List<Connection>> connections = new EnumMap<>(DayType.class);
		Map<String, List<Connection>> dropped = new LinkedHashMap<>();
		Map<DayType, Map<String, LineTimetable>> byDayType =
			Map.of(DayType.WEEKDAY, timetables, DayType.HOLIDAY, holidayTimetables);
		for (DayType dayType : DayType.values()) {
			List<Connection> dayConnections = new ArrayList<>();
			int trip = 0;
			for (Map.Entry<String, LineTimetable> entry : byDayType.get(dayType).entrySet()) {
				String line = KricStationMatcher.lineName(entry.getKey());
				TrainConnectionBuilder.Result result = TrainConnectionBuilder.build(
					trainStops(entry.getValue(), stationIds), pairs(ridesByLine.get(line)), trip);
				dayConnections.addAll(result.connections());
				if (!result.dropped().isEmpty()) {
					dropped.computeIfAbsent(line + " " + dayType, key -> new ArrayList<>()).addAll(result.dropped());
				}
				trip = result.nextTrip();
			}
			connections.put(dayType, dayConnections);
		}

		transactionTemplate.executeWithoutResult(status -> replace(edges, connections));
		logResult(ridesByLine, estimatedByLine, transfers.size(), stations,
			Duration.ofNanos(System.nanoTime() - startedAt));
		logConnections(connections, dropped, stations);
	}

	private static Set<StationPair> pairs(RideEdgeBuilder.Result rides) {
		return rides.edges().stream()
			.map(edge -> new StationPair(edge.fromStationId(), edge.toStationId()))
			.collect(Collectors.toSet());
	}

	private static Map<String, Long> idsByName(List<StationRow> stations, String line) {
		return stations.stream()
			.filter(station -> station.line().equals(line))
			.collect(Collectors.toMap(StationRow::name, StationRow::id));
	}

	/** 시각표 정차를 우리 역 ID로 변환, 연결되지 않는 정차(수도권 밖 등)는 제외 */
	private static List<TrainStop> trainStops(LineTimetable timetable, Map<KricRouteStation, Long> stationIds) {
		List<TrainStop> stops = new ArrayList<>();
		for (StationTimetable station : timetable.stations()) {
			Long stationId = stationIds.get(station.station());
			if (stationId == null) {
				continue;
			}
			for (KricStop stop : station.stops()) {
				stops.add(new TrainStop(stop.trainNo(), stationId, stop.arrival(), stop.departure()));
			}
		}
		return stops;
	}

	/** 이름·지역이 같은 역끼리 양방향 환승 구간 생성 */
	static List<Edge> transfers(List<StationRow> stations, BigDecimal minutes) {
		Map<String, List<StationRow>> groups = stations.stream()
			.collect(Collectors.groupingBy(station -> station.name() + "|" + station.region(), TreeMap::new,
				Collectors.toList()));
		List<Edge> edges = new ArrayList<>();
		for (List<StationRow> group : groups.values()) {
			for (StationRow from : group) {
				for (StationRow to : group) {
					if (from.id() != to.id()) {
						edges.add(new Edge(from.id(), to.id(), EdgeKind.TRANSFER, minutes));
					}
				}
			}
		}
		return edges;
	}

	private void replace(List<Edge> edges, Map<DayType, List<Connection>> connections) {
		// 다른 적재가 실행 중이면 대기 없이 실패
		if (!Boolean.TRUE.equals(jdbcTemplate.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class,
			LOAD_LOCK_KEY))) {
			throw new IllegalStateException("다른 지하철 구간 적재가 실행 중입니다. 끝난 뒤 다시 실행하세요.");
		}
		jdbcTemplate.update("DELETE FROM train_connections");
		connections.forEach((dayType, dayConnections) -> jdbcTemplate.batchUpdate(INSERT_CONNECTION_SQL, dayConnections,
			CONNECTION_BATCH_SIZE, (ps, connection) -> {
				ps.setString(1, dayType.name());
				ps.setInt(2, connection.trip());
				ps.setLong(3, connection.fromStationId());
				ps.setInt(4, connection.departureSeconds());
				ps.setLong(5, connection.toStationId());
				ps.setInt(6, connection.arrivalSeconds());
			}));
		jdbcTemplate.update("DELETE FROM subway_edges");
		jdbcTemplate.batchUpdate(INSERT_SQL, new BatchPreparedStatementSetter() {
			@Override
			public void setValues(PreparedStatement ps, int i) throws SQLException {
				Edge edge = edges.get(i);
				ps.setLong(1, edge.fromStationId());
				ps.setLong(2, edge.toStationId());
				ps.setString(3, edge.kind().name());
				ps.setBigDecimal(4, edge.minutes());
			}

			@Override
			public int getBatchSize() {
				return edges.size();
			}
		});
	}

	private void logResult(Map<String, RideEdgeBuilder.Result> ridesByLine, Map<String, List<RideEdge>> estimatedByLine,
		int transfers, List<StationRow> stations, Duration elapsed) {
		Map<Long, StationRow> byId = stations.stream()
			.collect(Collectors.toMap(StationRow::id, station -> station));
		int rides = ridesByLine.values().stream().mapToInt(result -> result.edges().size()).sum();
		int estimated = estimatedByLine.values().stream().mapToInt(List::size).sum();
		log.info("지하철 구간 적재 완료: 소요 {}.{}초", elapsed.toSeconds(), String.format("%03d", elapsed.toMillisPart()));
		log.info("  열차 이동 {}개 (시각표 {}개 + 좌표 추정 {}개), 환승 {}개", rides + estimated, rides, estimated, transfers);
		ridesByLine.forEach((line, result) -> {
			List<RideEdge> estimatedEdges = estimatedByLine.getOrDefault(line, List.of());
			List<RideEdge> edges = Stream.concat(result.edges().stream(), estimatedEdges.stream()).toList();
			long connected = edges.stream().flatMap(edge -> Stream.of(edge.fromStationId(),
				edge.toStationId())).distinct().count();
			long lineStations = stations.stream().filter(station -> station.line().equals(line)).count();
			log.info("  {}: 구간 {}개, 이어진 역 {}/{}개", line, edges.size(), connected, lineStations);
			if (!estimatedEdges.isEmpty()) {
				log.info("    시각표가 없어 좌표 거리로 추정한 구간 {}개: {}", estimatedEdges.size(), estimatedEdges.stream()
					.map(edge -> Objects.requireNonNull(byId.get(edge.fromStationId())).name() + "→"
						+ Objects.requireNonNull(byId.get(edge.toStationId())).name() + " " + edge.minutes() + "분")
					.toList());
			}
			edges.stream()
				.filter(edge -> edge.minutes().compareTo(SUSPICIOUS_MINUTES) > 0)
				.forEach(edge -> log.warn("    {}분이 넘는 구간: {} → {} {}분 (열차 {}편)", SUSPICIOUS_MINUTES,
					Objects.requireNonNull(byId.get(edge.fromStationId())).name(),
					Objects.requireNonNull(byId.get(edge.toStationId())).name(), edge.minutes(), edge.trains()));
			result.rare().forEach(edge -> log.warn("    열차가 {}편뿐이라 뺀 구간 (시각표 오류일 수 있음): {} → {} {}분",
				edge.trains(), Objects.requireNonNull(byId.get(edge.fromStationId())).name(),
				Objects.requireNonNull(byId.get(edge.toStationId())).name(), edge.minutes()));
		});
	}

	private static void logConnections(Map<DayType, List<Connection>> connections,
		Map<String, List<Connection>> dropped, List<StationRow> stations) {
		Map<Long, StationRow> byId = stations.stream()
			.collect(Collectors.toMap(StationRow::id, station -> station));
		connections.forEach((dayType, dayConnections) -> log.info("  열차 연결 {}: {}개 (운행 {}개)", dayType,
			dayConnections.size(), dayConnections.stream().mapToInt(Connection::trip).distinct().count()));
		dropped.forEach((line, lineDropped) -> log.warn("    {}: 열차가 적어 뺀 연결 {}개 (시각표 오류일 수 있음), 예: {}", line,
			lineDropped.size(), lineDropped.stream().limit(3)
				.map(connection -> Objects.requireNonNull(byId.get(connection.fromStationId())).name() + "→"
					+ Objects.requireNonNull(byId.get(connection.toStationId())).name())
				.toList()));
	}

	record Edge(long fromStationId, long toStationId, EdgeKind kind, BigDecimal minutes) {
	}
}
