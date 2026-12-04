package com.hoesikday.backend.restaurant.loader;

import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.restaurant.entity.RestaurantSyncRun;
import com.hoesikday.backend.restaurant.repository.RestaurantSyncRunRepository;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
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
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 정제 CSV로 restaurants 테이블을 동기화한다.
 * <ul>
 *   <li>CSV에 있는 가게: 새 가게는 추가하고, 이미 있는 가게는 내용이 바뀐 경우에만 갱신한다
 *       (폐업 처리됐던 가게는 다시 영업 중으로)</li>
 *   <li>CSV에 없는 영업 중 가게: closed_at을 기록해 폐업 처리한다 (장소 후보가 참조할 수 있어 지우지 않는다)</li>
 *   <li>실행마다 restaurant_sync_runs에 결과(추가·갱신·폐업 건수, 성공/실패)를 남긴다</li>
 *   <li>여러 적재가 동시에 실행되면 먼저 시작한 하나만 진행하고 나머지는 실패로 기록한다</li>
 * </ul>
 * load-restaurants profile로 실행할 때만 빈으로 등록되므로 평소 서버 실행에는 영향이 없다.
 */
@Slf4j
@Component
@Profile(RestaurantCsvLoader.PROFILE)
@EnableConfigurationProperties(RestaurantLoadProperties.class)
@RequiredArgsConstructor
public class RestaurantCsvLoader implements ApplicationRunner {

	static final String PROFILE = "load-restaurants";

	/** restaurant_sync_runs.source 값 (공공데이터포털, VARCHAR(10)) */
	private static final String SOURCE = "DATA_GO_KR";

	private static final int BATCH_SIZE = 1_000;

	private static final List<String> HEADER =
		List.of("license_no", "name", "category", "road_address", "longitude", "latitude");

	/**
	 * 동시 실행을 막는 PostgreSQL advisory lock 키 (이 적재 작업 전용으로 정한 임의의 값).
	 * 트랜잭션 단위 잠금이라 커밋·롤백 때 자동으로 풀린다. (테스트에서 잠금을 재현하려고 package-private)
	 */
	static final long LOAD_LOCK_KEY = 0x5245_5354_4C4FL;

	/** 비교에 쓰는 현재 테이블 값. location은 geometry로 바꿔 경도(ST_X)·위도(ST_Y)를 꺼낸다 */
	private static final String EXISTING_SQL = """
		SELECT license_no, display_name, category, road_address,
		       ST_X(location::geometry) AS longitude, ST_Y(location::geometry) AS latitude,
		       closed_at IS NULL AS active
		  FROM restaurants
		""";

	/**
	 * 새 가게와 내용이 바뀐 가게만 실행한다 (바뀌지 않은 가게는 보내지 않는다).
	 * kakao_place_id, created_at은 갱신하지 않는다 (카카오 매칭 결과와 최초 적재 시각 보존).
	 * closed_at = NULL: 폐업 처리됐다가 원본에 다시 나타난 가게를 영업 중으로 되돌린다.
	 * ST_MakePoint는 (경도, 위도) 순서다.
	 */
	private static final String UPSERT_SQL = """
		INSERT INTO restaurants (license_no, display_name, category, road_address, location, created_at, updated_at)
		VALUES (?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?, ?)
		ON CONFLICT (license_no) DO UPDATE SET
		    display_name = EXCLUDED.display_name,
		    category = EXCLUDED.category,
		    road_address = EXCLUDED.road_address,
		    location = EXCLUDED.location,
		    updated_at = EXCLUDED.updated_at,
		    closed_at = NULL
		""";

	private static final String CLOSE_SQL =
		"UPDATE restaurants SET closed_at = ?, updated_at = ? WHERE license_no = ?";

	private final JdbcTemplate jdbcTemplate;
	private final TransactionTemplate transactionTemplate;
	private final RestaurantSyncRunRepository syncRunRepository;
	private final RestaurantLoadProperties properties;

	@Override
	public void run(ApplicationArguments args) {
		Path csvPath = Path.of(properties.csvPath()).toAbsolutePath();
		if (!Files.isRegularFile(csvPath)) {
			throw new IllegalStateException("음식점 정제 CSV가 없습니다: " + csvPath);
		}

		// 실행 이력은 적재 트랜잭션 밖에서 저장한다: 적재가 롤백돼도 실패 기록은 남아야 한다
		RestaurantSyncRun syncRun = syncRunRepository.save(RestaurantSyncRun.start(SOURCE));
		log.info("음식점 적재 시작 (sync run #{}): {}", syncRun.getId(), csvPath);
		long startedAt = System.nanoTime();

		SyncResult result;
		try {
			// 전체를 한 트랜잭션으로 묶는다: 중간에 실패하면 전부 롤백되어 테이블이 반쯤 갱신된 상태로 남지 않는다
			result = transactionTemplate.execute(status -> sync(csvPath, LocalDateTime.now()));
		} catch (RuntimeException e) {
			syncRun.fail(failureMessage(e));
			try {
				syncRunRepository.save(syncRun);
			} catch (RuntimeException saveError) {
				// 이력 저장 실패가 원래 적재 오류를 덮지 않도록, 원래 예외에 붙여서 함께 던진다
				e.addSuppressed(saveError);
			}
			throw e;
		}
		syncRun.succeed(result.inserted(), result.updated(), result.closed());
		syncRunRepository.save(syncRun);

		logResult(result, Duration.ofNanos(System.nanoTime() - startedAt));
	}

	private SyncResult sync(Path csvPath, LocalDateTime now) {
		// 다른 적재가 실행 중이면 기다리지 않고 실패한다 (기다렸다 이어서 실행하면 같은 CSV를 두 번 적재할 뿐이다)
		if (!Boolean.TRUE.equals(jdbcTemplate.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class,
			LOAD_LOCK_KEY))) {
			throw new IllegalStateException("다른 음식점 적재가 실행 중입니다. 끝난 뒤 다시 실행하세요.");
		}

		// 관리번호 → 현재 값. 잠금을 잡은 뒤에 읽어야 앞선 적재가 커밋한 결과를 기준으로 비교한다
		Map<String, Existing> existing = new HashMap<>();
		jdbcTemplate.query(EXISTING_SQL, rs -> {
			existing.put(rs.getString("license_no"), new Existing(
				rs.getString("display_name"),
				rs.getString("category"),
				rs.getString("road_address"),
				rs.getDouble("longitude"),
				rs.getDouble("latitude"),
				rs.getBoolean("active")
			));
		});

		Map<RestaurantCategory, Integer> categoryCounts = new EnumMap<>(RestaurantCategory.class);
		// reWriteBatchedInserts로 여러 행이 한 문장이 되면, 같은 문장 안의 중복 관리번호는 ON CONFLICT로 처리되지 않고 오류가 난다
		Set<String> csvLicenseNos = new HashSet<>();
		List<Row> toUpsert = new ArrayList<>();
		int inserted = 0;
		int updated = 0;
		int reopened = 0;

		try (Reader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8);
			 CSVParser parser = CSVParser.parse(reader, csvFormat())) {
			if (!HEADER.equals(parser.getHeaderNames())) {
				throw new IllegalStateException("CSV 헤더가 다릅니다. 기대: " + HEADER + ", 실제: " + parser.getHeaderNames());
			}

			for (CSVRecord record : parser) {
				Row row = Row.from(record);
				if (!csvLicenseNos.add(row.licenseNo())) {
					throw new IllegalStateException(
						"음식점 CSV " + (record.getRecordNumber() + 1) + "행: 관리번호가 중복됩니다: " + row.licenseNo());
				}
				categoryCounts.merge(row.category(), 1, Integer::sum);

				Existing current = existing.get(row.licenseNo());
				if (current == null) {
					inserted++;
				} else if (current.sameAs(row)) {
					// 바뀐 게 없으면 UPDATE하지 않는다: PostgreSQL은 UPDATE마다 새 행 버전을 만들어 테이블·인덱스가 커진다
					continue;
				} else {
					updated++;
					if (!current.active()) {
						reopened++;
					}
				}
				toUpsert.add(row);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("음식점 CSV를 읽지 못했습니다: " + csvPath, e);
		}

		// 영업 중이었는데 이번 CSV에 없는 가게 → 폐업 처리
		List<String> toClose = existing.entrySet().stream()
			.filter(entry -> entry.getValue().active() && !csvLicenseNos.contains(entry.getKey()))
			.map(Map.Entry::getKey)
			.toList();
		// 쓰기 전에 검사한다: 잘린 CSV라면 아무것도 쓰지 않고 바로 중단된다
		checkCloseRatio(toClose.size(), existing);

		executeInBatches(UPSERT_SQL, toUpsert, (ps, row) -> {
			ps.setString(1, row.licenseNo());
			ps.setString(2, row.name());
			ps.setString(3, row.category().name());
			ps.setString(4, row.roadAddress());
			ps.setDouble(5, row.longitude());
			ps.setDouble(6, row.latitude());
			ps.setObject(7, now);
			ps.setObject(8, now);
		});
		executeInBatches(CLOSE_SQL, toClose, (ps, licenseNo) -> {
			ps.setObject(1, now);
			ps.setObject(2, now);
			ps.setString(3, licenseNo);
		});

		int total = csvLicenseNos.size();
		return new SyncResult(total, inserted, updated, total - inserted - updated, reopened, toClose.size(),
			categoryCounts);
	}

	private void checkCloseRatio(int closing, Map<String, Existing> existing) {
		long activeBefore = existing.values().stream().filter(Existing::active).count();
		if (activeBefore > 0 && closing > activeBefore * properties.maxCloseRatio()) {
			throw new IllegalStateException(String.format(
				"폐업 처리 대상이 너무 많습니다: %d건 (영업 중 %d건의 %.1f%%, 허용 %.1f%%). "
					+ "CSV가 잘렸거나 다른 파일인지 확인하세요. 의도한 것이면 --restaurant.load.max-close-ratio 값을 올려 실행하세요.",
				closing, activeBefore, 100.0 * closing / activeBefore, 100 * properties.maxCloseRatio()));
		}
	}

	/** 항목 하나의 값을 PreparedStatement에 넣는다 */
	@FunctionalInterface
	private interface StatementSetter<T> {
		void setValues(PreparedStatement ps, T item) throws SQLException;
	}

	/**
	 * items를 BATCH_SIZE 단위로 나눠 batch 실행한다.
	 * (JdbcTemplate의 batchSize 인자 버전과 ParameterizedPreparedStatementSetter는 Spring 7.1에서 deprecated 되어 직접 나눈다)
	 */
	private <T> void executeInBatches(String sql, List<T> items, StatementSetter<T> setter) {
		for (int from = 0; from < items.size(); from += BATCH_SIZE) {
			List<T> chunk = items.subList(from, Math.min(from + BATCH_SIZE, items.size()));
			jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
				@Override
				public void setValues(PreparedStatement ps, int i) throws SQLException {
					setter.setValues(ps, chunk.get(i));
				}

				@Override
				public int getBatchSize() {
					return chunk.size();
				}
			});
		}
	}

	private void logResult(SyncResult result, Duration elapsed) {
		Map<String, Object> table = jdbcTemplate.queryForMap(
			"SELECT count(*) AS total, count(*) FILTER (WHERE closed_at IS NULL) AS active FROM restaurants");

		log.info("음식점 적재 완료: 소요 {}.{}초", elapsed.toSeconds(), String.format("%03d", elapsed.toMillisPart()));
		log.info("  CSV {}건 → 추가 {}건, 갱신 {}건 (그중 영업 재개 {}건), 변경 없음 {}건, 폐업 처리 {}건",
			result.total(), result.inserted(), result.updated(), result.reopened(), result.unchanged(), result.closed());
		log.info("  테이블: 영업 중 {}건 / 전체 {}건", table.get("active"), table.get("total"));
		result.categoryCounts().forEach((category, count) ->
			log.info("  {} ({}): {}건", category.getLabel(), category, count));
	}

	private static CSVFormat csvFormat() {
		return CSVFormat.DEFAULT.builder()
			.setHeader()
			.setSkipHeaderRecord(true)
			.get();
	}

	/** 감싼 예외만 보면 원인을 알 수 없는 경우가 많아(예: DataIntegrityViolation) 가장 안쪽 원인을 함께 남긴다 */
	private static String failureMessage(RuntimeException e) {
		Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
		return cause == e ? e.toString() : e + System.lineSeparator() + "원인: " + cause;
	}

	/**
	 * 동기화 결과
	 *
	 * @param updated   이미 있던 가게 중 내용이 바뀌어 갱신한 수 (영업 재개 포함)
	 * @param unchanged 이미 있던 가게 중 바뀐 게 없어 건너뛴 수
	 */
	private record SyncResult(
		int total,
		int inserted,
		int updated,
		int unchanged,
		int reopened,
		int closed,
		Map<RestaurantCategory, Integer> categoryCounts
	) {
	}

	/** 테이블에 이미 있는 가게의 현재 값 (CSV와 비교해 바뀌었는지 판단한다) */
	private record Existing(
		String displayName,
		String category,
		String roadAddress,
		double longitude,
		double latitude,
		boolean active
	) {

		/**
		 * CSV 행과 내용이 같고 영업 중이면 true.
		 * 좌표는 CSV 문자열 → double → PostGIS(float8)로 저장되어 값이 그대로 보존되므로 정확히 비교한다.
		 */
		boolean sameAs(Row row) {
			return active
				&& displayName.equals(row.name())
				&& category.equals(row.category().name())
				&& Objects.equals(roadAddress, row.roadAddress())
				&& Double.compare(longitude, row.longitude()) == 0
				&& Double.compare(latitude, row.latitude()) == 0;
		}
	}

	/** 정제 CSV 한 줄 */
	private record Row(
		String licenseNo,
		String name,
		RestaurantCategory category,
		String roadAddress,
		double longitude,
		double latitude
	) {

		static Row from(CSVRecord record) {
			try {
				String roadAddress = record.get("road_address");
				return new Row(
					record.get("license_no"),
					record.get("name"),
					RestaurantCategory.valueOf(record.get("category")),
					roadAddress.isBlank() ? null : roadAddress,
					Double.parseDouble(record.get("longitude")),
					Double.parseDouble(record.get("latitude"))
				);
			} catch (IllegalArgumentException e) {
				// 헤더가 1행이므로 데이터 n번째 레코드는 파일의 n+1행
				throw new IllegalStateException(
					"음식점 CSV " + (record.getRecordNumber() + 1) + "행을 읽지 못했습니다: " + record, e);
			}
		}
	}
}
