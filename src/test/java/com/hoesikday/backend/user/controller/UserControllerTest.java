package com.hoesikday.backend.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.user.token.DeviceTokens;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 사용자 API를 실제 PostgreSQL 컨테이너와 함께 요청부터 DB 저장까지 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, subway_stations CASCADE");
	}

	@Test
	void 사용자를_만들면_201과_토큰을_돌려주고_DB에는_해시만_저장한다() throws Exception {
		String body = createUser("{\"name\":\"  박대리  \"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.userId").isNumber())
			.andReturn().getResponse().getContentAsString();
		long userId = ((Number) JsonPath.read(body, "$.data.userId")).longValue();
		String token = JsonPath.read(body, "$.data.token");

		Map<String, Object> user = jdbcTemplate.queryForMap(
			"SELECT name, drinks, diet_tags, home_type, home_station_id FROM users WHERE id = ?", userId);
		assertThat(user).containsEntry("name", "박대리")
			.containsEntry("drinks", true)
			.containsEntry("diet_tags", "")
			.containsEntry("home_type", "STA");
		assertThat(user.get("home_station_id")).isNull();

		Map<String, Object> deviceToken = jdbcTemplate.queryForMap(
			"SELECT user_id, token_hash, user_agent, revoked_at FROM device_tokens WHERE user_id = ?", userId);
		assertThat(deviceToken).containsEntry("token_hash", DeviceTokens.hash(token))
			.containsEntry("user_agent", "JUnit-Browser/1.0");
		assertThat(deviceToken.get("revoked_at")).isNull();
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM device_tokens WHERE token_hash = ?", Long.class, token)).isZero();
	}

	@Test
	void 내_정보를_함께_보내면_그대로_저장한다() throws Exception {
		long gangnam2 = station("강남", "2호선");
		long gangnamSinbundang = station("강남", "신분당선");

		String body = createUser("""
			{"name":"박대리","homeStationId":%d,"dietTags":["PORK","SEAFOOD","PORK"],"dietNote":" 오이 ","drinks":false}"""
			.formatted(gangnamSinbundang))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		long userId = ((Number) JsonPath.read(body, "$.data.userId")).longValue();

		Map<String, Object> user = jdbcTemplate.queryForMap(
			"SELECT name, drinks, diet_tags, diet_note, home_station_id FROM users WHERE id = ?", userId);
		assertThat(user).containsEntry("name", "박대리")
			.containsEntry("drinks", false)
			.containsEntry("diet_tags", "SEAFOOD,PORK")
			.containsEntry("diet_note", "오이")
			// 같은 역의 다른 호선 ID를 보내도 대표 역(역 검색의 stationId)으로 저장한다
			.containsEntry("home_station_id", gangnam2);
	}

	@Test
	void 없는_역이면_404이고_사용자를_만들지_않는다() throws Exception {
		createUser("""
			{"name":"박대리","homeStationId":999999}""")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("TRANSIT_404_1"));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM device_tokens", Long.class)).isZero();
	}

	@Test
	void 모르는_음식_코드나_긴_직접_입력은_400이다() throws Exception {
		createUser("""
			{"name":"박대리","dietTags":["CHOCOLATE"]}""").andExpect(status().isBadRequest());
		createUser("""
			{"name":"박대리","dietNote":"%s"}""".formatted("가".repeat(101)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("못 먹는 음식 직접 입력은 100자 이하로 입력하세요."));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
	}

	@Test
	void 사용자마다_다른_토큰을_발급한다() throws Exception {
		String first = JsonPath.read(createUser("{\"name\":\"박대리\"}").andReturn().getResponse().getContentAsString(),
			"$.data.token");
		String second = JsonPath.read(createUser("{\"name\":\"박대리\"}").andReturn().getResponse().getContentAsString(),
			"$.data.token");

		assertThat(first).isNotEqualTo(second);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(2);
	}

	@Test
	void 브라우저_정보가_길면_300자로_잘라_저장한다() throws Exception {
		createUser("{\"name\":\"박대리\"}", "a".repeat(500)).andExpect(status().isCreated());

		assertThat(jdbcTemplate.queryForObject("SELECT user_agent FROM device_tokens", String.class)).hasSize(300);
	}

	@Test
	void 브라우저_정보가_없어도_만든다() throws Exception {
		mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"박대리\"}"))
			.andExpect(status().isCreated());

		assertThat(jdbcTemplate.queryForObject("SELECT user_agent FROM device_tokens", String.class)).isNull();
	}

	@Test
	void 이름이_비어_있으면_400이고_아무것도_저장하지_않는다() throws Exception {
		createUser("{\"name\":\"   \"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"))
			.andExpect(jsonPath("$.message").value("이름을 입력하세요."));
		createUser("{}").andExpect(status().isBadRequest());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
	}

	@Test
	void 이름이_20자를_넘으면_400이다() throws Exception {
		createUser("{\"name\":\"" + "가".repeat(20) + "\"}").andExpect(status().isCreated());
		createUser("{\"name\":\"" + "가".repeat(21) + "\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("이름은 20자 이하로 입력하세요."));
	}

	private long station(String name, String line) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES (?, ?, 'SEOUL', ST_SetSRID(ST_MakePoint(127.0, 37.5), 4326)::geography)
			RETURNING id""", Long.class, name, line);
	}

	private ResultActions createUser(String json) throws Exception {
		return createUser(json, "JUnit-Browser/1.0");
	}

	private ResultActions createUser(String json, String userAgent) throws Exception {
		MockHttpServletRequestBuilder request = post("/api/users")
			.contentType(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.USER_AGENT, userAgent)
			.content(json);
		return mockMvc.perform(request);
	}
}
