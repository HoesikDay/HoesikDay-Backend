package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.transit.entity.StationRegion;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 정제 CSV로 subway_stations 테이블을 동기화한다.
 * <ul>
 *   <li>(역 이름, 호선)이 같으면 같은 역으로 본다. 새 역은 추가하고, 이미 있는 역은 지역·좌표·역 코드가 바뀐 경우에만 갱신한다
 *       (역 ID가 유지되어 집 근처역·구간·막차가 가리키는 역이 바뀌지 않는다)</li>
 *   <li>CSV에 없는 역은 지우지 않고 경고만 남긴다. 사용자 집 근처역, 구간, 막차가 역을 참조하고 있어
 *       지우면 그 데이터가 깨진다. 역 이름이 바뀐 경우(예: 당고개 → 불암산)는 확인 후 직접 정리한다</li>
 *   <li>여러 적재가 동시에 실행되면 먼저 시작한 하나만 진행한다</li>
 * </ul>
 * 음식점 적재와 달리 실행 이력 테이블은 두지 않는다: 역 데이터는 1년에 한두 번 손으로 적재하고 770개 정도라 로그로 충분하다.
 * load-stations profile로 실행할 때만 빈으로 등록되므로 평소 서버 실행에는 영향이 없다.
 */
@Slf4j
@Component
@Profile(StationCsvLoader.PROFILE)
@EnableConfigurationProperties(StationLoadProperties.class)
@RequiredArgsConstructor
public class StationCsvLoader implements ApplicationRunner {

	static final String PROFILE = "load-stations";

	private static final List<String> HEADER =
		List.of("name", "line", "region", "longitude", "latitude", "source_code");

	/**
	 * 동시 실행을 막는 PostgreSQL advisory lock 키 (이 적재 작업 전용으로 정한 임의의 값, 음식점 적재와 다르다).
	 * 트랜잭션 단위 잠금이라 커밋·롤백 때 자동으로 풀린다. (테스트에서 잠금을 재현하려고 package-private)
	 */
	static final long LOAD_LOCK_KEY = 0x5354_4154_494FL;

	private static final String EXISTING_SQL = """
		SELECT name, line, region, source_code,
		       ST_X(location::geometry) AS longitude, ST_Y(location::geometry) AS latitude
		  FROM subway_stations
		""";

	/** 새 역과 내용이 바뀐 역만 실행한다. ST_MakePoint는 (경도, 위도) 순서다 */
	private static final String UPSERT_SQL = """
		INSERT INTO subway_stations (name, line, region, location, source_code)
		VALUES (?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
		ON CONFLICT (name, line) DO UPDATE SET
		    region = EXCLUDED.region,
		    location = EXCLUDED.location,
		    source_code = EXCLUDED.source_code
		""";

	private final JdbcTemplate jdbcTemplate;
	private final TransactionTemplate transactionTemplate;
	private final StationLoadProperties properties;

	@Override
	public void run(ApplicationArguments args) {
		Path csvPath = Path.of(properties.csvPath()).toAbsolutePath();
		if (!Files.isRegularFile(csvPath)) {
			throw new IllegalStateException("지하철역 정제 CSV가 없습니다: " + csvPath);
		}

		log.info("지하철역 적재 시작: {}", csvPath);
		long startedAt = System.nanoTime();
		// 전체를 한 트랜잭션으로 묶는다: 중간에 실패하면 전부 롤백되어 테이블이 반쯤 갱신된 상태로 남지 않는다
		SyncResult result = transactionTemplate.execute(status -> sync(readCsv(csvPath)));
		logResult(Objects.requireNonNull(result), Duration.ofNanos(System.nanoTime() - startedAt));
	}

	/** CSV를 끝까지 읽고 검사한 뒤에 DB를 건드린다: 형식이 틀린 파일이면 아무것도 쓰지 않는다 */
	private List<Row> readCsv(Path csvPath) {
		List<Row> rows = new ArrayList<>();
		Set<Key> keys = new HashSet<>();
		try (Reader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8);
			 CSVParser parser = CSVParser.parse(reader, csvFormat())) {
			if (!HEADER.equals(parser.getHeaderNames())) {
				throw new IllegalStateException("CSV 헤더가 다릅니다. 기대: " + HEADER + ", 실제: " + parser.getHeaderNames());
			}
			for (CSVRecord record : parser) {
				Row row = Row.from(record);
				// 중복 키가 있으면 ON CONFLICT 때문에 뒤 행이 앞 행을 조용히 덮어쓴다: 정제가 잘못된 것이므로 멈춘다
				if (!keys.add(row.key())) {
					throw new IllegalStateException(
						"지하철역 CSV " + (record.getRecordNumber() + 1) + "행: 역 이름·호선이 중복됩니다: " + row.key());
				}
				rows.add(row);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("지하철역 CSV를 읽지 못했습니다: " + csvPath, e);
		}
		return rows;
	}

	private SyncResult sync(List<Row> rows) {
		// 다른 적재가 실행 중이면 기다리지 않고 실패한다 (기다렸다 이어서 실행하면 같은 CSV를 두 번 적재할 뿐이다)
		if (!Boolean.TRUE.equals(jdbcTemplate.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class,
			LOAD_LOCK_KEY))) {
			throw new IllegalStateException("다른 지하철역 적재가 실행 중입니다. 끝난 뒤 다시 실행하세요.");
		}

		// 잠금을 잡은 뒤에 읽어야 앞선 적재가 커밋한 결과를 기준으로 비교한다
		Map<Key, Existing> existing = new HashMap<>();
		jdbcTemplate.query(EXISTING_SQL, rs -> {
			existing.put(new Key(rs.getString("name"), rs.getString("line")), new Existing(
				rs.getString("region"),
				rs.getString("source_code"),
				rs.getDouble("longitude"),
				rs.getDouble("latitude")
			));
		});

		List<Row> toUpsert = new ArrayList<>();
		int inserted = 0;
		int updated = 0;
		for (Row row : rows) {
			Existing current = existing.get(row.key());
			if (current == null) {
				inserted++;
			} else if (current.sameAs(row)) {
				// 바뀐 게 없으면 UPDATE하지 않는다: PostgreSQL은 UPDATE마다 새 행 버전을 만든다
				continue;
			} else {
				updated++;
			}
			toUpsert.add(row);
		}

		Set<Key> csvKeys = new HashSet<>();
		rows.forEach(row -> csvKeys.add(row.key()));
		List<Key> missing = existing.keySet().stream()
			.filter(key -> !csvKeys.contains(key))
			.sorted()
			.toList();

		if (!toUpsert.isEmpty()) {
			jdbcTemplate.batchUpdate(UPSERT_SQL, new BatchPreparedStatementSetter() {
				@Override
				public void setValues(PreparedStatement ps, int i) throws SQLException {
					Row row = toUpsert.get(i);
					ps.setString(1, row.name());
					ps.setString(2, row.line());
					ps.setString(3, row.region().name());
					ps.setDouble(4, row.longitude());
					ps.setDouble(5, row.latitude());
					ps.setString(6, row.sourceCode());
				}

				@Override
				public int getBatchSize() {
					return toUpsert.size();
				}
			});
		}

		return new SyncResult(rows.size(), inserted, updated, rows.size() - inserted - updated, missing);
	}

	private void logResult(SyncResult result, Duration elapsed) {
		log.info("지하철역 적재 완료: 소요 {}.{}초", elapsed.toSeconds(), String.format("%03d", elapsed.toMillisPart()));
		log.info("  CSV {}개 → 추가 {}개, 갱신 {}개, 변경 없음 {}개",
			result.total(), result.inserted(), result.updated(), result.unchanged());
		if (!result.missing().isEmpty()) {
			log.warn("  CSV에 없는 역 {}개는 지우지 않았습니다 (이름이 바뀐 역이면 참조를 옮긴 뒤 직접 정리하세요): {}",
				result.missing().size(), result.missing());
		}
		jdbcTemplate.query("SELECT line, count(*) AS stations FROM subway_stations GROUP BY line ORDER BY line",
			rs -> {
				log.info("  {}: {}개", rs.getString("line"), rs.getLong("stations"));
			});
	}

	private static CSVFormat csvFormat() {
		return CSVFormat.DEFAULT.builder()
			.setHeader()
			.setSkipHeaderRecord(true)
			.get();
	}

	/** 같은 역인지 판단하는 키 (subway_stations의 유니크 제약과 같다) */
	record Key(String name, String line) implements Comparable<Key> {

		@Override
		public int compareTo(Key other) {
			int byName = name.compareTo(other.name);
			return byName != 0 ? byName : line.compareTo(other.line);
		}

		@Override
		public String toString() {
			return name + " " + line;
		}
	}

	/**
	 * 동기화 결과
	 *
	 * @param missing 테이블에는 있는데 이번 CSV에 없는 역 (지우지 않는다)
	 */
	record SyncResult(int total, int inserted, int updated, int unchanged, List<Key> missing) {
	}

	/** 테이블에 이미 있는 역의 현재 값 (CSV와 비교해 바뀌었는지 판단한다) */
	private record Existing(String region, String sourceCode, double longitude, double latitude) {

		/** 좌표는 CSV 문자열 → double → PostGIS(float8)로 저장되어 값이 그대로 보존되므로 정확히 비교한다 */
		boolean sameAs(Row row) {
			return region.equals(row.region().name())
				&& Objects.equals(sourceCode, row.sourceCode())
				&& Double.compare(longitude, row.longitude()) == 0
				&& Double.compare(latitude, row.latitude()) == 0;
		}
	}

	/** 정제 CSV 한 줄 */
	private record Row(String name, String line, StationRegion region, double longitude, double latitude,
					   String sourceCode) {

		Key key() {
			return new Key(name, line);
		}

		static Row from(CSVRecord record) {
			try {
				String name = record.get("name");
				String line = record.get("line");
				if (name.isBlank() || line.isBlank()) {
					throw new IllegalArgumentException("역 이름과 호선은 비어 있을 수 없습니다");
				}
				String sourceCode = record.get("source_code");
				return new Row(
					name,
					line,
					StationRegion.valueOf(record.get("region")),
					Double.parseDouble(record.get("longitude")),
					Double.parseDouble(record.get("latitude")),
					sourceCode.isBlank() ? null : sourceCode
				);
			} catch (IllegalArgumentException e) {
				// 헤더가 1행이므로 데이터 n번째 레코드는 파일의 n+1행
				throw new IllegalStateException(
					"지하철역 CSV " + (record.getRecordNumber() + 1) + "행을 읽지 못했습니다: " + record, e);
			}
		}
	}
}
