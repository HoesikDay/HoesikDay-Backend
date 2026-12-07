package com.hoesikday.backend.user.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.address.service.LocatedAddress;
import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.transit.entity.SubwayStation;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** User를 실제 DB(PostgreSQL)에 저장하고 다시 읽어 기본값과 못 먹는 음식 저장 형식을 확인한다. */
@SpringBootTest
@Transactional
@Import(TestcontainersConfiguration.class)
class UserPersistenceTest {

	@Autowired
	private EntityManager em;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 새_사용자는_마셔요_근처역_유형_빈_음식_목록이다() {
		Long id = save(User.builder().name("홍길동").build());

		User found = em.find(User.class, id);
		assertThat(found.isDrinks()).isTrue();
		assertThat(found.getHomeType()).isEqualTo(HomeType.STA);
		assertThat(found.getDietTags()).isEmpty();
		assertThat(found.getHomeStation()).isNull();
		assertThat(dietTagsColumn(id)).isEmpty();
	}

	@Test
	void 내_정보를_바꾸면_save_없이도_저장된다() {
		Long id = save(User.builder().name("홍길동").build());
		User user = em.find(User.class, id);

		user.updateProfile("김철수", Set.of(DietTag.PORK, DietTag.SEAFOOD), "오이", false);
		em.flush();
		em.clear();

		User found = em.find(User.class, id);
		assertThat(found.getName()).isEqualTo("김철수");
		assertThat(found.getDietTags()).containsExactly(DietTag.SEAFOOD, DietTag.PORK);
		assertThat(found.getDietNote()).isEqualTo("오이");
		assertThat(found.isDrinks()).isFalse();
		assertThat(dietTagsColumn(id)).isEqualTo("SEAFOOD,PORK");
	}

	@Test
	void 못_먹는_음식을_비우면_빈_문자열로_저장된다() {
		Long id = save(User.builder().name("홍길동").build());
		em.find(User.class, id).updateProfile("홍길동", Set.of(DietTag.VEGAN), null, true);
		em.flush();

		em.find(User.class, id).updateProfile("홍길동", Set.of(), null, true);
		em.flush();

		assertThat(dietTagsColumn(id)).isEmpty();
	}

	@Test
	void 집_주소와_회사_좌표는_위도_경도를_바꾸지_않고_저장한다() {
		Long id = save(User.builder().name("홍길동").build());
		User user = em.find(User.class, id);

		// 강남파이낸스센터 근처 (위도 37.5, 경도 127.0)
		user.chooseHomeAddress(
			new LocatedAddress(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, GeoPoints.of(37.5000, 127.0364)));
		user.changeOffice(new LocatedAddress(TestAddresses.PANGYO, TestAddresses.PANGYO_KEY, GeoPoints.of(37.3947, 127.1112)));
		em.flush();
		em.clear();

		Map<String, Object> row = jdbcTemplate.queryForMap("""
			SELECT home_type, home_road_address, home_address_key, office_address_key, ST_Y(home_location::geometry) AS home_lat, ST_X(home_location::geometry) AS home_lng,
			       ST_Y(office_location::geometry) AS office_lat, ST_SRID(office_location::geometry) AS srid
			FROM users WHERE id = ?""", id);
		assertThat(row).containsEntry("home_type", "ADD")
			.containsEntry("home_road_address", "서울특별시 강남구 테헤란로 152")
			.containsEntry("home_address_key", TestAddresses.GANGNAM_KEY)
			.containsEntry("office_address_key", TestAddresses.PANGYO_KEY)
			.containsEntry("home_lat", 37.5000)
			.containsEntry("home_lng", 127.0364)
			.containsEntry("office_lat", 37.3947)
			.containsEntry("srid", 4326);

		User found = em.find(User.class, id);
		assertThat(GeoPoints.latitude(found.getHomeLocation())).isEqualTo(37.5000);
		assertThat(GeoPoints.longitude(found.getOfficeLocation())).isEqualTo(127.1112);
	}

	@Test
	void 집은_근처역과_주소_중_하나만_저장한다() {
		Long stationId = jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES ('사용자저장테스트역', '2호선', 'SEOUL', ST_SetSRID(ST_MakePoint(127.0276, 37.4979), 4326)::geography)
			RETURNING id""", Long.class);
		Long id = save(User.builder().name("홍길동").build());

		em.find(User.class, id).chooseHomeAddress(
			new LocatedAddress(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, GeoPoints.of(37.5, 127.03)));
		em.flush();
		em.find(User.class, id).chooseHomeStation(em.find(SubwayStation.class, stationId));
		em.flush();
		em.clear();

		Map<String, Object> row = jdbcTemplate.queryForMap(
			"SELECT home_type, home_station_id, home_road_address, home_location FROM users WHERE id = ?", id);
		assertThat(row).containsEntry("home_type", "STA").containsEntry("home_station_id", stationId);
		assertThat(row.get("home_road_address")).isNull();
		assertThat(row.get("home_location")).isNull();

		em.find(User.class, id).chooseHomeAddress(
			new LocatedAddress(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, GeoPoints.of(37.5, 127.03)));
		em.flush();
		assertThat(jdbcTemplate.queryForMap("SELECT home_type, home_station_id FROM users WHERE id = ?", id))
			.containsEntry("home_type", "ADD").containsEntry("home_station_id", null);

		em.find(User.class, id).clearHome();
		em.flush();
		assertThat(jdbcTemplate.queryForMap(
			"SELECT home_type, home_station_id, home_road_address, home_location FROM users WHERE id = ?", id))
			.containsEntry("home_type", "STA").containsEntry("home_station_id", null)
			.containsEntry("home_road_address", null).containsEntry("home_location", null);
	}

	private Long save(User user) {
		em.persist(user);
		em.flush();
		em.clear();
		return user.getId();
	}

	private String dietTagsColumn(Long id) {
		return jdbcTemplate.queryForObject("SELECT diet_tags FROM users WHERE id = ?", String.class, id);
	}
}
