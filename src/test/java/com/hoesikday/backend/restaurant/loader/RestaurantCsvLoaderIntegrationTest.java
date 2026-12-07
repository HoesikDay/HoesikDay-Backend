package com.hoesikday.backend.restaurant.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.restaurant.entity.Restaurant;
import com.hoesikday.backend.restaurant.repository.RestaurantSyncRunRepository;
import com.hoesikday.backend.room.entity.MemberRole;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Map;
import java.util.UUID;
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
 * 적재기 빈은 load-restaurants profile에서만 만들어지므로(만들어지면 기동 때 바로 적재한다)
 * 테스트마다 CSV 경로와 폐업 허용 비율을 바꿔 직접 생성한다.
 * reWriteBatchedInserts는 load-restaurants profile과 같게 켠다.
 */
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.reWriteBatchedInserts=true")
@Import(TestcontainersConfiguration.class)
class RestaurantCsvLoaderIntegrationTest {

	private static final String HEADER = "license_no,name,category,road_address,longitude,latitude";

	private static final String A = "A-1,장수삼계탕,KOREAN,서울특별시 종로구 종로31길 46-3,126.9991321,37.5717383";
	private static final String B = "B-1,역삼호프,PUB,,127.0348980,37.4997191";
	private static final String C = "C-1,\"스시, 오마카세\",JAPANESE,\"서울특별시 강남구 테헤란로 152, 지하1층\",127.0366288,37.4998101";

	/** 폐업 비율 검사를 사실상 끈 값: 가게 몇 개로 폐업 시나리오를 만들기 위해 쓴다 */
	private static final double NO_CLOSE_LIMIT = 1.0;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private RestaurantSyncRunRepository syncRunRepository;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private EntityManager em;

	@TempDir
	private Path tempDir;

	private final AtomicInteger csvCount = new AtomicInteger();

	@BeforeEach
	void cleanUp() {
		// restaurants를 참조하는 장소 후보 등도 CASCADE로 함께 비운다
		jdbcTemplate.execute("TRUNCATE restaurants, restaurant_sync_runs CASCADE");
	}

	@Test
	void 처음_적재하면_CSV의_모든_가게를_추가한다() {
		load(csv(A, B, C));

		assertLastRun("SUCCESS", 3, 0, 0);
		assertThat(restaurant("A-1")).containsEntry("display_name", "장수삼계탕")
			.containsEntry("category", "KOREAN")
			.containsEntry("road_address", "서울특별시 종로구 종로31길 46-3")
			.containsEntry("longitude", 126.9991321)
			.containsEntry("latitude", 37.5717383)
			.containsEntry("closed_at", null);
		// 도로명 주소가 빈 값이면 null, 쉼표가 들어간 값은 따옴표로 감싼 CSV 그대로 읽는다
		assertThat(restaurant("B-1")).containsEntry("road_address", null);
		assertThat(restaurant("C-1")).containsEntry("display_name", "스시, 오마카세")
			.containsEntry("road_address", "서울특별시 강남구 테헤란로 152, 지하1층");
	}

	@Test
	void 같은_CSV를_다시_적재하면_아무것도_갱신하지_않는다() {
		Path csv = csv(A, B, C);
		load(csv);
		Object updatedAt = restaurant("A-1").get("updated_at");
		long sequence = idSequence();

		load(csv);

		assertLastRun("SUCCESS", 0, 0, 0);
		assertThat(restaurant("A-1")).containsEntry("updated_at", updatedAt);
		// 바뀐 게 없으면 문장을 보내지 않으므로 ON CONFLICT가 id 시퀀스를 소비하지도 않는다
		assertThat(idSequence()).isEqualTo(sequence);
	}

	@Test
	void 내용이_바뀐_가게만_갱신하고_카카오_매칭_결과는_유지한다() {
		load(csv(A, B, C));
		jdbcTemplate.update("UPDATE restaurants SET kakao_place_id = '12345' WHERE license_no = 'A-1'");
		Object unchangedUpdatedAt = restaurant("C-1").get("updated_at");

		load(csv(
			"A-1,장수삼계탕 본점,KOREAN,서울특별시 종로구 종로31길 46-3,126.9991321,37.5717383",
			"B-1,역삼호프,PUB,,127.0349980,37.4997191",
			C));

		assertLastRun("SUCCESS", 0, 2, 0);
		assertThat(restaurant("A-1")).containsEntry("display_name", "장수삼계탕 본점")
			.containsEntry("kakao_place_id", "12345");
		assertThat(restaurant("B-1")).containsEntry("longitude", 127.0349980);
		assertThat(restaurant("C-1")).containsEntry("updated_at", unchangedUpdatedAt);
	}

	@Test
	void CSV에서_빠진_가게는_폐업_처리하고_다시_나타나면_영업_중으로_되돌린다() {
		load(csv(A, B, C));

		load(csv(A, B), NO_CLOSE_LIMIT);
		assertLastRun("SUCCESS", 0, 0, 1);
		assertThat(restaurant("C-1").get("closed_at")).isNotNull();

		load(csv(A, B, C));
		assertLastRun("SUCCESS", 0, 1, 0);
		assertThat(restaurant("C-1")).containsEntry("closed_at", null);
	}

	@Test
	void 관리번호가_중복되면_실패로_기록하고_아무것도_바꾸지_않는다() {
		load(csv(A));

		assertThatThrownBy(() -> load(csv("A-1,바뀐이름,KOREAN,,126.9991321,37.5717383", B, B)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("4행: 관리번호가 중복됩니다: B-1");

		assertLastRun("FAILED", 0, 0, 0);
		assertThat(lastRun().get("error")).asString().contains("관리번호가 중복됩니다");
		assertThat(restaurant("A-1")).containsEntry("display_name", "장수삼계탕");
		assertThat(count("SELECT count(*) FROM restaurants")).isEqualTo(1);
	}

	@Test
	void 폐업_비율이_허용치를_넘으면_DB에_쓰기_전에_중단한다() {
		load(csv(A, B, C));

		// 3곳 중 2곳(67%) 폐업 대상 > 허용 50%
		assertThatThrownBy(() -> load(csv("A-1,바뀐이름,KOREAN,,126.9991321,37.5717383",
			"D-1,새가게,ETC,,127.0,37.5"), 0.5))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("폐업 처리 대상이 너무 많습니다");

		assertLastRun("FAILED", 0, 0, 0);
		assertThat(restaurant("A-1")).containsEntry("display_name", "장수삼계탕");
		assertThat(count("SELECT count(*) FROM restaurants WHERE license_no = 'D-1'")).isZero();
		assertThat(count("SELECT count(*) FROM restaurants WHERE closed_at IS NOT NULL")).isZero();
	}

	@Test
	void 다른_적재가_실행_중이면_실패로_기록한다() throws Exception {
		// 다른 적재가 잠금을 잡고 있는 상황: 별도 커넥션의 트랜잭션에서 같은 키로 잠금을 잡는다
		try (Connection other = dataSource.getConnection()) {
			other.setAutoCommit(false);
			try (PreparedStatement lock = other.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
				lock.setLong(1, RestaurantCsvLoader.LOAD_LOCK_KEY);
				lock.execute();
			}

			assertThatThrownBy(() -> load(csv(A)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("다른 음식점 적재가 실행 중입니다");
			assertLastRun("FAILED", 0, 0, 0);

			other.rollback();
		}

		// 잠금이 풀리면 정상 적재
		load(csv(A));
		assertLastRun("SUCCESS", 1, 0, 0);
	}

	@Test
	void 폐업한_음식점을_가리키는_장소_후보는_예외_없이_restaurant가_null이다() {
		load(csv(A, B));
		Long candidateId = transactionTemplate.execute(status -> venueCandidateFor("A-1"));

		load(csv(B), NO_CLOSE_LIMIT);

		// Restaurant의 @SQLRestriction("closed_at IS NULL") 때문에 폐업 음식점은 조회되지 않는다
		VenueCandidate candidate = transactionTemplate.execute(status -> em.find(VenueCandidate.class, candidateId));
		assertThat(candidate).isNotNull();
		assertThat(candidate.getRestaurant()).isNull();
	}

	private void load(Path csv) {
		load(csv, 0.1);
	}

	private void load(Path csv, double maxCloseRatio) {
		new RestaurantCsvLoader(jdbcTemplate, transactionTemplate, syncRunRepository,
			new RestaurantLoadProperties(csv.toString(), maxCloseRatio))
			.run(new DefaultApplicationArguments());
	}

	private Path csv(String... rows) {
		try {
			Path path = tempDir.resolve("restaurants-" + csvCount.incrementAndGet() + ".csv");
			return Files.writeString(path, HEADER + "\n" + String.join("\n", rows) + "\n");
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private Map<String, Object> restaurant(String licenseNo) {
		return jdbcTemplate.queryForMap("""
			SELECT display_name, category, road_address, kakao_place_id, closed_at, updated_at,
			       ST_X(location::geometry) AS longitude, ST_Y(location::geometry) AS latitude
			  FROM restaurants WHERE license_no = ?
			""", licenseNo);
	}

	private Map<String, Object> lastRun() {
		return jdbcTemplate.queryForMap("SELECT * FROM restaurant_sync_runs ORDER BY id DESC LIMIT 1");
	}

	private void assertLastRun(String status, int inserted, int updated, int closed) {
		assertThat(lastRun())
			.containsEntry("status", status)
			.containsEntry("inserted", inserted)
			.containsEntry("updated", updated)
			.containsEntry("closed", closed);
	}

	private long idSequence() {
		return count("SELECT last_value FROM " + jdbcTemplate.queryForObject(
			"SELECT pg_get_serial_sequence('restaurants', 'id')", String.class));
	}

	private long count(String sql) {
		return jdbcTemplate.queryForObject(sql, Long.class);
	}

	/** 회식 → 참여자 → 장소 후보를 만들어 음식점에 연결하고 후보 ID를 돌려준다 */
	private Long venueCandidateFor(String licenseNo) {
		Restaurant restaurant = em.createQuery("select r from Restaurant r where r.licenseNo = :licenseNo",
			Restaurant.class).setParameter("licenseNo", licenseNo).getSingleResult();

		User user = User.builder().name("테스트").build();
		em.persist(user);
		Room room = Room.builder().host(user).code(UUID.randomUUID().toString().substring(0, 12))
			.type(RoomType.FLASH).title("회식").officeRoadAddress("주소").duration(RoomDuration.TWO_HOURS).build();
		em.persist(room);
		RoomMember member = RoomMember.builder().user(user).room(room).role(MemberRole.HOST)
			.officeRoadAddress("주소").drinks(true).build();
		em.persist(member);
		VenueCandidate candidate = VenueCandidate.builder().room(room).restaurant(restaurant).addedBy(member)
			.name(restaurant.getDisplayName()).category(restaurant.getCategory()).build();
		em.persist(candidate);
		return candidate.getId();
	}
}
