package com.hoesikday.backend.transit.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.kric.KricClient;
import com.hoesikday.backend.transit.kric.KricRouteStation;
import com.hoesikday.backend.transit.kric.KricStop;
import com.hoesikday.backend.transit.loader.KricStationMatcher.UnmatchedStationsException;
import com.hoesikday.backend.transit.loader.KricTimetableStore.LineTimetable;
import com.hoesikday.backend.transit.loader.KricTimetableStore.StationTimetable;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 구간·열차 연결 적재기를 실제 PostgreSQL(PostGIS) 컨테이너에 실행한다. KRIC API는 부르지 않는다:
 * 모든 노선의 평일·휴일 시각표 파일을 임시 폴더에 미리 만들어 두면 적재기는 파일만 읽는다.
 * <p>
 * 적재기 빈은 load-subway-edges profile에서만 만들어지므로(만들어지면 기동 때 바로 적재한다) 테스트마다 직접 생성한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SubwayEdgeLoaderIntegrationTest {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private KricClient kricClient;

	@Autowired
	private JsonMapper jsonMapper;

	@TempDir
	private Path dataDir;

	/** 2호선 지선 역 (실제 좌표: 위도, 경도) */
	private static final Map<String, double[]> BRANCH_STATIONS = Map.ofEntries(
		Map.entry("성수", new double[] {37.5446280, 127.0559830}),
		Map.entry("용답", new double[] {37.5620660, 127.0508786}),
		Map.entry("신답", new double[] {37.5698470, 127.0470480}),
		Map.entry("용두", new double[] {37.5740120, 127.0381100}),
		Map.entry("신설동", new double[] {37.5746530, 127.0251580}),
		Map.entry("신도림", new double[] {37.5088150, 126.8912220}),
		Map.entry("도림천", new double[] {37.5145589, 126.8825860}),
		Map.entry("양천구청", new double[] {37.5123294, 126.8655930}),
		Map.entry("신정네거리", new double[] {37.5202180, 126.8528490}),
		Map.entry("까치산", new double[] {37.5322000, 126.8464500}));

	private long cityHall1;
	private long jonggak1;
	private long cityHall2;
	private long euljiro2;

	@BeforeEach
	void setUp() {
		// subway_stations를 참조하는 구간·막차·사용자 집 근처역도 CASCADE로 함께 비운다
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
		cityHall1 = PlaceFixtures.station(jdbcTemplate, "시청", "1호선", 37.5657, 126.9769);
		jonggak1 = PlaceFixtures.station(jdbcTemplate, "종각", "1호선", 37.5702, 126.9831);
		cityHall2 = PlaceFixtures.station(jdbcTemplate, "시청", "2호선", 37.5640, 126.9770);
		euljiro2 = PlaceFixtures.station(jdbcTemplate, "을지로입구", "2호선", 37.5660, 126.9822);
		// 2호선 지선은 시각표가 없어 좌표 거리로 추정한다: 추정할 역이 있어야 적재가 된다
		BRANCH_STATIONS.forEach((name, coordinate) ->
			PlaceFixtures.station(jdbcTemplate, name, "2호선", coordinate[0], coordinate[1]));

		// 적재기는 모든 노선의 파일을 읽는다: 빈 파일을 깔아 두고 테스트에 쓰는 노선만 덮어쓴다
		KricStationMatcher.LINES.keySet().forEach(lineCode -> {
			write(lineCode);
			write(DayType.HOLIDAY, lineCode);
		});
		write("1",
			station("S1", "1", "151", "시청", stop("1001", "080000"), stop("1002", "081230")),
			station("S1", "1", "152", "종각", stop("1001", "080230"), stop("1002", "081000")));
		write("2",
			station("S1", "2", "201", "시청", stop("2001", "090000")),
			station("S1", "2", "202", "을지로입구", stop("2001", "090200")));
	}

	@Test
	void 시각표로_열차_이동_구간을_만들고_같은_역끼리_환승을_만든다() {
		loader().run(new DefaultApplicationArguments());

		List<Long> mainStations = List.of(cityHall1, jonggak1, cityHall2, euljiro2);
		assertThat(edges()).filteredOn(edge -> mainStations.contains((Long) edge.toArray()[0])).containsExactlyInAnyOrder(
			tuple(cityHall1, jonggak1, "RIDE", new BigDecimal("2.50")),
			tuple(jonggak1, cityHall1, "RIDE", new BigDecimal("2.50")),
			tuple(cityHall2, euljiro2, "RIDE", new BigDecimal("2.00")),
			// 이름·지역이 같은 시청 1호선·2호선은 양방향 환승
			tuple(cityHall1, cityHall2, "TRANSFER", new BigDecimal("4.00")),
			tuple(cityHall2, cityHall1, "TRANSFER", new BigDecimal("4.00")));
		// 2호선 지선 8구간은 양방향으로 추정한다
		assertThat(edges()).filteredOn(edge -> !mainStations.contains((Long) edge.toArray()[0])).hasSize(16);
	}

	@Test
	void 평일_휴일_열차_연결을_만들고_휴일_시각표가_없는_노선은_평일_시각표를_쓴다() {
		// 1호선만 휴일 시각표가 있다
		write(DayType.HOLIDAY, "1",
			station("S1", "1", "151", "시청", stop("1101", "100000")),
			station("S1", "1", "152", "종각", stop("1101", "100200")));

		loader().run(new DefaultApplicationArguments());

		assertThat(connections()).containsExactlyInAnyOrder(
			tuple("WEEKDAY", cityHall1, 28_800, jonggak1, 28_950),
			tuple("WEEKDAY", jonggak1, 29_400, cityHall1, 29_550),
			tuple("WEEKDAY", cityHall2, 32_400, euljiro2, 32_520),
			tuple("HOLIDAY", cityHall1, 36_000, jonggak1, 36_120),
			tuple("HOLIDAY", cityHall2, 32_400, euljiro2, 32_520));
		// 운행마다 다른 번호다
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(DISTINCT trip) FROM train_connections WHERE day_type = 'WEEKDAY'", Integer.class)).isEqualTo(3);
	}

	@Test
	void 다시_적재하면_기존_구간을_지우고_같은_결과로_만든다() {
		loader().run(new DefaultApplicationArguments());
		List<Tuple> first = edges();
		// 시각표에 없는 구간이 남아 있으면 지운다
		jdbcTemplate.update("INSERT INTO subway_edges (from_station_id, to_station_id, kind, minutes) "
			+ "VALUES (?, ?, 'RIDE', 9.99)", euljiro2, jonggak1);

		List<Tuple> firstConnections = connections();
		jdbcTemplate.update("INSERT INTO train_connections (day_type, trip, from_station_id, departure_seconds, "
			+ "to_station_id, arrival_seconds) VALUES ('WEEKDAY', 99, ?, 0, ?, 60)", euljiro2, jonggak1);

		loader().run(new DefaultApplicationArguments());

		assertThat(edges()).containsExactlyInAnyOrderElementsOf(first);
		assertThat(connections()).containsExactlyInAnyOrderElementsOf(firstConnections);
	}

	@Test
	void 우리_역과_연결되지_않는_역이_있으면_구간을_건드리지_않고_멈춘다() {
		loader().run(new DefaultApplicationArguments());
		List<Tuple> before = edges();
		write("2",
			station("S1", "2", "201", "시청", stop("2001", "090000")),
			station("S1", "2", "299", "새로생긴역", stop("2001", "090200")));

		assertThatThrownBy(() -> loader().run(new DefaultApplicationArguments()))
			.isInstanceOf(UnmatchedStationsException.class)
			.hasMessageContaining("2호선 새로생긴역");
		assertThat(edges()).hasSameSizeAs(before);
	}

	@Test
	void 역이_없으면_역을_먼저_적재하라고_멈춘다() {
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");

		assertThatThrownBy(() -> loader().run(new DefaultApplicationArguments()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("load-stations");
	}

	private SubwayEdgeLoader loader() {
		SubwayEdgeLoadProperties properties =
			new SubwayEdgeLoadProperties(dataDir.toString(), false, BigDecimal.valueOf(4));
		return new SubwayEdgeLoader(jdbcTemplate, transactionTemplate, properties, kricClient, jsonMapper);
	}

	private List<Tuple> edges() {
		return jdbcTemplate.query("SELECT from_station_id, to_station_id, kind, minutes FROM subway_edges",
			(rs, rowNum) -> tuple(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getBigDecimal(4)));
	}

	private List<Tuple> connections() {
		return jdbcTemplate.query("SELECT day_type, from_station_id, departure_seconds, to_station_id, arrival_seconds "
				+ "FROM train_connections",
			(rs, rowNum) -> tuple(rs.getString(1), rs.getLong(2), rs.getInt(3), rs.getLong(4), rs.getInt(5)));
	}

	private void write(String lineCode, StationTimetable... stations) {
		write(DayType.WEEKDAY, lineCode, stations);
	}

	private void write(DayType dayType, String lineCode, StationTimetable... stations) {
		Path file = dataDir.resolve(dayType.name().toLowerCase(Locale.ROOT)).resolve(lineCode + ".json");
		file.getParent().toFile().mkdirs();
		jsonMapper.writeValue(file.toFile(), new LineTimetable(lineCode, LocalDateTime.now(), List.of(stations)));
	}

	private static StationTimetable station(String operator, String lineCode, String stationCode, String name,
		KricStop... stops) {
		return new StationTimetable(new KricRouteStation(operator, lineCode, stationCode, name, 0), List.of(stops));
	}

	private static KricStop stop(String trainNo, String departure) {
		return new KricStop(trainNo, null, departure);
	}
}
