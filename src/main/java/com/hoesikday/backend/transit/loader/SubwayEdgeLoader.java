package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.entity.EdgeKind;
import com.hoesikday.backend.transit.kric.KricClient;
import com.hoesikday.backend.transit.kric.KricRouteStation;
import com.hoesikday.backend.transit.kric.KricStop;
import com.hoesikday.backend.transit.loader.EstimatedRideEdges.Coordinate;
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
 * KRIC 노선정보·시각표로 subway_edges(열차 이동 구간 + 환승)와 train_connections(평일·휴일 열차 연결)를 다시 만든다.
 * <ol>
 *   <li>노선마다 저장된 평일·휴일 시각표 파일을 읽는다. 없으면 KRIC에서 받아 저장한다 ({@link KricTimetableStore}).
 *       휴일 시각표가 없는 노선(2호선)은 휴일에도 평일 시각표를 쓴다</li>
 *   <li>KRIC 역을 우리 역에 연결한다. 모르는 역이 있으면 DB를 건드리기 전에 멈춘다 ({@link KricStationMatcher})</li>
 *   <li>열차 순서로 이동 구간을 만든다 ({@link RideEdgeBuilder}). 시각표가 없는 2호선 지선은 좌표 거리로 추정한다
 *       ({@link EstimatedRideEdges})</li>
 *   <li>이름·지역이 같은 역(호선만 다른 같은 역)끼리 환승 구간을 만든다. 시간은 설정값 하나를 쓴다</li>
 *   <li>막차 계산용 열차 연결을 요일 구분마다 만든다 ({@link TrainConnectionBuilder}). 구간과 같은 시각표·같은 역 연결을 쓴다</li>
 *   <li>한 트랜잭션에서 기존 구간·연결을 지우고 새로 넣는다. 둘을 가리키는 데이터가 없어 ID가 바뀌어도 되고,
 *       같은 파일로 다시 적재하면 같은 결과가 된다</li>
 * </ol>
 * load-subway-edges profile로 실행할 때만 빈으로 등록되므로 평소 서버 실행에는 영향이 없다.
 * 역(subway_stations)을 먼저 적재해야 한다.
 */
@Slf4j
@Component
@Profile(SubwayEdgeLoader.PROFILE)
@EnableConfigurationProperties(SubwayEdgeLoadProperties.class)
public class SubwayEdgeLoader implements ApplicationRunner {

	static final String PROFILE = "load-subway-edges";

	/** 동시 실행을 막는 PostgreSQL advisory lock 키 (이 적재 작업 전용으로 정한 임의의 값, 역·음식점 적재와 다르다) */
	static final long LOAD_LOCK_KEY = 0x5355_4257_4159L;

	/** 이보다 긴 구간은 데이터가 이상할 수 있어 경고로 남긴다 (역 사이가 10분 넘는 곳은 드물다) */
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
	/** 열차 연결은 수십만 줄이라 나눠서 보낸다 */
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
		Map<Long, Coordinate> coordinates = new HashMap<>();
		jdbcTemplate.query(STATIONS_SQL, rs -> {
			long id = rs.getLong("id");
			stations.add(new StationRow(id, rs.getString("name"), rs.getString("line"), rs.getString("region")));
			coordinates.put(id, new Coordinate(rs.getDouble("latitude"), rs.getDouble("longitude")));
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
			// 휴일 시각표가 없는 노선(2호선)은 휴일에도 평일처럼 다닌다고 본다
			holidayTimetables.put(lineCode, holiday.hasNoStops() ? weekday : holiday);
		}

		// 모든 노선의 역을 먼저 연결해 본다: 모르는 역이 있으면 한 번에 다 알리고 DB는 그대로 둔다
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

	/** 시각표 정차를 우리 역 ID로 바꾼다. 우리 역과 연결되지 않는 정차(수도권 밖 등)는 뺀다 */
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

	/** 이름·지역이 같은 역(호선만 다른 같은 역)끼리 양방향 환승. 검색·가까운 역 묶음과 같은 기준이다 */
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
		// 다른 적재가 실행 중이면 기다리지 않고 실패한다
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

	/** subway_edges 한 줄 */
	record Edge(long fromStationId, long toStationId, EdgeKind kind, BigDecimal minutes) {
	}
}
