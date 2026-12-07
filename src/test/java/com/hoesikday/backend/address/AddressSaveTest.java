package com.hoesikday.backend.address;

import static com.hoesikday.backend.support.TestAddresses.DOWN_KEY;
import static com.hoesikday.backend.support.TestAddresses.GANGNAM;
import static com.hoesikday.backend.support.TestAddresses.GANGNAM_KEY;
import static com.hoesikday.backend.support.TestAddresses.NO_COORD_KEY;
import static com.hoesikday.backend.support.TestAddresses.PANGYO;
import static com.hoesikday.backend.support.TestAddresses.PANGYO_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.FakeJusoCoordConfiguration.FakeJusoCoordClient;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 집·회사 주소 저장: 주소 식별값(addressKey)으로 좌표를 조회해 위도·경도로 저장하는지 확인한다.
 * 행안부는 가짜(FakeJusoCoordConfiguration)이고, UTM-K → 위도·경도 변환은 테스트 DB(PostGIS)에서 실제로 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AddressSaveTest {

	/** 테헤란로 152 실제 좌표 (UTM-K 실제 응답을 PostGIS로 바꾼 값) */
	private static final double GANGNAM_LAT = 37.50002;
	private static final double GANGNAM_LNG = 127.03651;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private FakeJusoCoordClient fakeJusoCoordClient;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, subway_stations CASCADE");
		fakeJusoCoordClient.resetCalls();
	}

	@Test
	void 사용자를_만들_때_집과_회사_주소의_좌표를_위도_경도로_저장하고_집_근처_역을_알려준다() throws Exception {
		// 강남역: 테헤란로 152에서 약 800m
		jdbcTemplate.update("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES ('강남', '2호선', 'SEOUL', ST_SetSRID(ST_MakePoint(127.027621, 37.497942), 4326)::geography)""");

		String token = createUser("""
			{"name":"박대리","homeRoadAddress":" %s ","homeAddressKey":"%s",
			 "officeRoadAddress":"%s","officeAddressKey":"%s"}""".formatted(GANGNAM, GANGNAM_KEY, PANGYO, PANGYO_KEY));

		myInfo(token)
			.andExpect(jsonPath("$.data.homeType").value("ADD"))
			.andExpect(jsonPath("$.data.homeStation").doesNotExist())
			.andExpect(jsonPath("$.data.homeRoadAddress").value(GANGNAM))
			.andExpect(jsonPath("$.data.homeAddressKey").value(GANGNAM_KEY))
			.andExpect(jsonPath("$.data.homeNearestStation.name").value("강남"))
			.andExpect(jsonPath("$.data.officeRoadAddress").value(PANGYO))
			.andExpect(jsonPath("$.data.officeAddressKey").value(PANGYO_KEY));
		assertLocation("SELECT ST_Y(home_location::geometry) AS lat, ST_X(home_location::geometry) AS lng FROM users",
			GANGNAM_LAT, GANGNAM_LNG);
		assertThat(jdbcTemplate.queryForObject("SELECT office_location IS NOT NULL FROM users", Boolean.class)).isTrue();
	}

	@Test
	void 집은_근처역과_주소를_함께_보낼_수_없고_사용자도_만들지_않는다() throws Exception {
		long station = jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES ('역삼', '2호선', 'SEOUL', ST_SetSRID(ST_MakePoint(127.0364, 37.5006), 4326)::geography)
			RETURNING id""", Long.class);

		postUser("""
			{"name":"박대리","homeStationId":%d,"homeRoadAddress":"%s","homeAddressKey":"%s"}"""
			.formatted(station, GANGNAM, GANGNAM_KEY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("USER_400_1"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
	}

	@Test
	void 집을_주소로_바꾸면_근처역을_지우고_근처역으로_바꾸면_주소를_지운다() throws Exception {
		long station = jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES ('역삼', '2호선', 'SEOUL', ST_SetSRID(ST_MakePoint(127.0364, 37.5006), 4326)::geography)
			RETURNING id""", Long.class);
		String token = createUser("""
			{"name":"박대리","homeStationId":%d}""".formatted(station));

		updateMyInfo(token, """
			{"homeRoadAddress":"%s","homeAddressKey":"%s"}""".formatted(GANGNAM, GANGNAM_KEY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.homeType").value("ADD"))
			.andExpect(jsonPath("$.data.homeStation").doesNotExist())
			.andExpect(jsonPath("$.data.homeNearestStation.name").value("역삼"));

		updateMyInfo(token, """
			{"homeStationId":%d}""".formatted(station))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.homeType").value("STA"))
			.andExpect(jsonPath("$.data.homeStation.name").value("역삼"))
			.andExpect(jsonPath("$.data.homeRoadAddress").doesNotExist())
			.andExpect(jsonPath("$.data.homeAddressKey").doesNotExist())
			.andExpect(jsonPath("$.data.homeNearestStation").doesNotExist());
		assertThat(jdbcTemplate.queryForObject("SELECT home_location IS NULL FROM users", Boolean.class)).isTrue();

		updateMyInfo(token, """
			{"homeStationId":%d,"homeRoadAddress":"%s","homeAddressKey":"%s"}""".formatted(station, GANGNAM, GANGNAM_KEY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("USER_400_1"));
	}

	@Test
	void 주소와_식별값_중_하나만_보내거나_식별값_형식이_틀리면_400이다() throws Exception {
		String token = createUser("""
			{"name":"박대리"}""");

		updateMyInfo(token, """
			{"officeRoadAddress":"%s"}""".formatted(GANGNAM))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_1"));
		updateMyInfo(token, """
			{"homeAddressKey":"%s"}""".formatted(GANGNAM_KEY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_1"));
		updateMyInfo(token, """
			{"officeRoadAddress":"%s","officeAddressKey":"152"}""".formatted(GANGNAM))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요."));

		assertThat(fakeJusoCoordClient.calls()).isZero();
	}

	@Test
	void 좌표가_없는_주소는_400이고_행안부_장애면_503이며_어느_항목도_바뀌지_않는다() throws Exception {
		String token = createUser("""
			{"name":"박대리"}""");

		updateMyInfo(token, """
			{"officeRoadAddress":"%s","officeAddressKey":"%s"}""".formatted(GANGNAM, NO_COORD_KEY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_2"));
		// 이름과 함께 보내도 주소 좌표를 못 찾으면 이름도 바뀌지 않는다
		updateMyInfo(token, """
			{"name":"김과장","homeRoadAddress":"%s","homeAddressKey":"%s"}""".formatted(GANGNAM, DOWN_KEY))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("ADDRESS_503_2"));

		myInfo(token)
			.andExpect(jsonPath("$.data.name").value("박대리"))
			.andExpect(jsonPath("$.data.homeRoadAddress").doesNotExist())
			.andExpect(jsonPath("$.data.officeRoadAddress").doesNotExist());
	}

	@Test
	void 회식_회사의_좌표를_저장하고_미리_채운_방장_회사로_참여하면_행안부를_다시_부르지_않는다() throws Exception {
		String host = createUser("""
			{"name":"박대리"}""");
		String guest = createUser("""
			{"name":"김팀장"}""");

		String created = mockMvc.perform(post("/api/rooms").header(HttpHeaders.AUTHORIZATION, "Bearer " + host)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"type":"FLASH","title":"번개","officeRoadAddress":"%s","officeAddressKey":"%s",
					 "startTime":"19:00","duration":"TWO_HOURS"}""".formatted(GANGNAM, GANGNAM_KEY)))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String code = JsonPath.read(created, "$.data.code");
		assertThat(fakeJusoCoordClient.calls()).isEqualTo(1);
		assertLocation("SELECT ST_Y(office_location::geometry) AS lat, ST_X(office_location::geometry) AS lng FROM rooms",
			GANGNAM_LAT, GANGNAM_LNG);
		// 내 정보 회사가 비어 있었으므로 회식 회사로 채운다 (좌표 포함)
		myInfo(host).andExpect(jsonPath("$.data.officeAddressKey").value(GANGNAM_KEY));

		mockMvc.perform(get("/api/rooms/invite/" + code))
			.andExpect(jsonPath("$.data.hostOfficeRoadAddress").value(GANGNAM))
			.andExpect(jsonPath("$.data.hostOfficeAddressKey").value(GANGNAM_KEY));

		mockMvc.perform(post("/api/rooms/invite/" + code + "/members").header(HttpHeaders.AUTHORIZATION, "Bearer " + guest)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"officeRoadAddress":"%s","officeAddressKey":"%s"}""".formatted(GANGNAM, GANGNAM_KEY)))
			.andExpect(status().isCreated());

		assertThat(fakeJusoCoordClient.calls()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("""
			SELECT count(*) FROM room_members
			WHERE office_address_key = ? AND ST_DWithin(office_location, (SELECT office_location FROM rooms), 0.1)""",
			Long.class, GANGNAM_KEY)).isEqualTo(2);
	}

	@Test
	void 회식_만들기에서_식별값이_없으면_400이고_회식도_만들지_않는다() throws Exception {
		String host = createUser("""
			{"name":"박대리"}""");

		mockMvc.perform(post("/api/rooms").header(HttpHeaders.AUTHORIZATION, "Bearer " + host)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"type":"FLASH","title":"번개","officeRoadAddress":"%s","startTime":"19:00","duration":"TWO_HOURS"}"""
					.formatted(GANGNAM)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("주소를 검색해서 고르세요."));
		mockMvc.perform(post("/api/rooms").header(HttpHeaders.AUTHORIZATION, "Bearer " + host)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"type":"FLASH","title":"번개","officeRoadAddress":"%s","officeAddressKey":"%s",
					 "startTime":"19:00","duration":"TWO_HOURS"}""".formatted(GANGNAM, DOWN_KEY)))
			.andExpect(status().isServiceUnavailable());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM rooms", Long.class)).isZero();
	}

	private String createUser(String json) throws Exception {
		String body = postUser(json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.token");
	}

	private ResultActions postUser(String json) throws Exception {
		return mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions myInfo(String token) throws Exception {
		return mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions updateMyInfo(String token, String json) throws Exception {
		return mockMvc.perform(patch("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private void assertLocation(String sql, double latitude, double longitude) {
		Map<String, Object> row = jdbcTemplate.queryForMap(sql);
		assertThat((Double) row.get("lat")).isCloseTo(latitude, within(0.00001));
		assertThat((Double) row.get("lng")).isCloseTo(longitude, within(0.00001));
	}
}
