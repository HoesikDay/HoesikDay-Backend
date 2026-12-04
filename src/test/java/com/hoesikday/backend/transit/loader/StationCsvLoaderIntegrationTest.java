package com.hoesikday.backend.transit.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hoesikday.backend.TestcontainersConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 적재기를 실제 PostgreSQL(PostGIS) 컨테이너에 실행해 동기화 동작을 확인한다.
 * <p>
 * 적재기 빈은 load-stations profile에서만 만들어지므로(만들어지면 기동 때 바로 적재한다) 테스트마다 직접 생성한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class StationCsvLoaderIntegrationTest {

	private static final String HEADER = "name,line,region,longitude,latitude,source_code";

	private static final String GANGNAM_2 = "강남,2호선,SEOUL,127.0276368,37.4979462,0222";
	private static final String GANGNAM_SB = "강남,신분당선,SEOUL,127.0278789,37.4973854,D007";
	private static final String YANGPYEONG_5 = "양평,5호선,SEOUL,126.8854000,37.5258000,0525";
	private static final String YANGPYEONG_GJ = "양평,경의중앙선,GYEONGGI,127.4918000,37.4927000,";

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private DataSource dataSource;

	@TempDir
	private Path tempDir;

	private final AtomicInteger csvCount = new AtomicInteger();

	@BeforeEach
	void cleanUp() {
		// subway_stations를 참조하는 구간·막차·사용자 집 근처역도 CASCADE로 함께 비운다
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
	}

	@Test
	void 처음_적재하면_CSV의_모든_역을_추가한다() {
		load(csv(GANGNAM_2, GANGNAM_SB, YANGPYEONG_5, YANGPYEONG_GJ));

		assertThat(count("SELECT count(*) FROM subway_stations")).isEqualTo(4);
		assertThat(station("강남", "신분당선"))
			.containsEntry("region", "SEOUL")
			.containsEntry("longitude", 127.0278789)
			.containsEntry("latitude", 37.4973854)
			.containsEntry("source_code", "D007");
		// 이름이 같아도 호선이 다르면 다른 역이고, 지역으로 구분된다. 빈 역 코드는 null
		assertThat(station("양평", "경의중앙선"))
			.containsEntry("region", "GYEONGGI")
			.containsEntry("source_code", null);
	}

	@Test
	void 같은_CSV를_다시_적재하면_아무것도_갱신하지_않는다() {
		Path csv = csv(GANGNAM_2, GANGNAM_SB);
		load(csv);
		long xmin = rowVersion("강남", "2호선");
		long sequence = idSequence();

		load(csv);

		// xmin은 행을 마지막으로 쓴 트랜잭션 ID: 같으면 UPDATE가 실행되지 않은 것이다
		assertThat(rowVersion("강남", "2호선")).isEqualTo(xmin);
		// 바뀐 게 없으면 문장을 보내지 않으므로 ON CONFLICT가 id 시퀀스를 소비하지도 않는다
		assertThat(idSequence()).isEqualTo(sequence);
	}

	@Test
	void 바뀐_역만_갱신하고_역_ID는_유지한다() {
		load(csv(GANGNAM_2, GANGNAM_SB));
		Object id = station("강남", "2호선").get("id");
		long untouched = rowVersion("강남", "신분당선");

		load(csv("강남,2호선,SEOUL,127.0276000,37.4979000,0222", GANGNAM_SB));

		assertThat(station("강남", "2호선"))
			.containsEntry("id", id)
			.containsEntry("longitude", 127.0276)
			.containsEntry("latitude", 37.4979);
		assertThat(rowVersion("강남", "신분당선")).isEqualTo(untouched);
	}

	@Test
	void CSV에서_빠진_역은_지우지_않는다() {
		load(csv(GANGNAM_2, GANGNAM_SB));

		load(csv(GANGNAM_2));

		// 집 근처역·구간·막차가 참조할 수 있어 남겨 둔다 (로그로 경고만 한다)
		assertThat(count("SELECT count(*) FROM subway_stations")).isEqualTo(2);
	}

	@Test
	void 역_이름과_호선이_중복되면_아무것도_쓰지_않고_멈춘다() {
		assertThatThrownBy(() -> load(csv(GANGNAM_2, GANGNAM_SB, "강남,2호선,SEOUL,127.0,37.5,")))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("4행: 역 이름·호선이 중복됩니다: 강남 2호선");

		assertThat(count("SELECT count(*) FROM subway_stations")).isZero();
	}

	@Test
	void 지역_값이_잘못된_행이_있으면_행_번호와_함께_멈춘다() {
		assertThatThrownBy(() -> load(csv(GANGNAM_2, "판교,신분당선,경기,127.1,37.39,D012")))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("지하철역 CSV 3행을 읽지 못했습니다");

		assertThat(count("SELECT count(*) FROM subway_stations")).isZero();
	}

	@Test
	void 헤더가_다른_파일이면_멈춘다() throws IOException {
		Path restaurants = Files.writeString(tempDir.resolve("restaurants.csv"),
			"license_no,name,category,road_address,longitude,latitude\nA-1,가게,KOREAN,,127.0,37.5\n");

		assertThatThrownBy(() -> load(restaurants))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("CSV 헤더가 다릅니다");
	}

	@Test
	void 다른_적재가_실행_중이면_멈춘다() throws Exception {
		// 다른 적재가 잠금을 잡고 있는 상황: 별도 커넥션의 트랜잭션에서 같은 키로 잠금을 잡는다
		try (Connection other = dataSource.getConnection()) {
			other.setAutoCommit(false);
			try (PreparedStatement lock = other.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
				lock.setLong(1, StationCsvLoader.LOAD_LOCK_KEY);
				lock.execute();
			}

			assertThatThrownBy(() -> load(csv(GANGNAM_2)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("다른 지하철역 적재가 실행 중입니다");
			assertThat(count("SELECT count(*) FROM subway_stations")).isZero();

			other.rollback();
		}

		// 잠금이 풀리면 정상 적재
		load(csv(GANGNAM_2));
		assertThat(count("SELECT count(*) FROM subway_stations")).isEqualTo(1);
	}

	private void load(Path csv) {
		new StationCsvLoader(jdbcTemplate, transactionTemplate, new StationLoadProperties(csv.toString()))
			.run(new DefaultApplicationArguments());
	}

	private Path csv(String... rows) {
		try {
			Path path = tempDir.resolve("stations-" + csvCount.incrementAndGet() + ".csv");
			return Files.writeString(path, HEADER + "\n" + String.join("\n", rows) + "\n");
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private Map<String, Object> station(String name, String line) {
		return jdbcTemplate.queryForMap("""
			SELECT id, region, source_code,
			       ST_X(location::geometry) AS longitude, ST_Y(location::geometry) AS latitude
			  FROM subway_stations WHERE name = ? AND line = ?
			""", name, line);
	}

	private long rowVersion(String name, String line) {
		return jdbcTemplate.queryForObject(
			"SELECT xmin::text::bigint FROM subway_stations WHERE name = ? AND line = ?", Long.class, name, line);
	}

	private long idSequence() {
		return count("SELECT last_value FROM " + jdbcTemplate.queryForObject(
			"SELECT pg_get_serial_sequence('subway_stations', 'id')", String.class));
	}

	private long count(String sql) {
		return jdbcTemplate.queryForObject(sql, Long.class);
	}
}
