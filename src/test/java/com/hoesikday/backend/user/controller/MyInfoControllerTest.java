package com.hoesikday.backend.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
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

/** 내 정보 조회·수정 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MyInfoControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	private CreateUserResponse user;
	private long gangnam2;
	private long gangnamSinbundang;
	private long yeoksam;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, subway_stations CASCADE");
		gangnam2 = station("강남", "2호선");
		gangnamSinbundang = station("강남", "신분당선");
		yeoksam = station("역삼", "2호선");
		user = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
	}

	@Test
	void 새_사용자의_내_정보는_기본값이다() throws Exception {
		getMyInfo()
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.userId").value(user.userId()))
			.andExpect(jsonPath("$.data.name").value("박대리"))
			.andExpect(jsonPath("$.data.homeStation").doesNotExist())
			.andExpect(jsonPath("$.data.dietTags", empty()))
			.andExpect(jsonPath("$.data.dietNote").doesNotExist())
			.andExpect(jsonPath("$.data.drinks").value(true))
			.andExpect(jsonPath("$.data.officeRoadAddress").doesNotExist());
	}

	@Test
	void 토큰이_없으면_내_정보를_볼_수_없다() throws Exception {
		mockMvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/api/users/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void 보낸_항목을_모두_바꾸면_응답과_다음_조회에_그대로_나온다() throws Exception {
		updateMyInfo("""
			{"name":" 김과장 ","homeStationId":%d,"dietTags":["PORK","SEAFOOD"],"dietNote":" 오이 ","drinks":false}"""
			.formatted(gangnam2))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("김과장"));

		getMyInfo()
			.andExpect(jsonPath("$.data.name").value("김과장"))
			.andExpect(jsonPath("$.data.homeStation.stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.homeStation.name").value("강남"))
			.andExpect(jsonPath("$.data.homeStation.regionLabel").value("서울"))
			.andExpect(jsonPath("$.data.homeStation.lines", contains("2호선", "신분당선")))
			.andExpect(jsonPath("$.data.dietTags[*].code", contains("SEAFOOD", "PORK")))
			.andExpect(jsonPath("$.data.dietTags[*].label", contains("해산물", "돼지고기")))
			.andExpect(jsonPath("$.data.dietNote").value("오이"))
			.andExpect(jsonPath("$.data.drinks").value(false));
	}

	@Test
	void 보내지_않은_항목은_그대로_둔다() throws Exception {
		// 술 여부만 바꾼다 (화면의 토글)
		updateMyInfo("""
			{"drinks":false}""").andExpect(status().isOk());

		// 다른 항목만 바꾼다: 앞에서 바꾼 술 여부가 기본값으로 돌아가면 안 된다
		updateMyInfo("""
			{"homeStationId":%d,"dietTags":["VEGAN"],"dietNote":"오이"}""".formatted(yeoksam))
			.andExpect(status().isOk());

		getMyInfo()
			.andExpect(jsonPath("$.data.name").value("박대리"))
			.andExpect(jsonPath("$.data.homeStation.stationId").value(yeoksam))
			.andExpect(jsonPath("$.data.dietTags[*].code", contains("VEGAN")))
			.andExpect(jsonPath("$.data.dietNote").value("오이"))
			.andExpect(jsonPath("$.data.drinks").value(false));
	}

	@Test
	void 빈_요청은_아무것도_바꾸지_않는다() throws Exception {
		updateMyInfo("{}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("박대리"))
			.andExpect(jsonPath("$.data.drinks").value(true));
	}

	@Test
	void 같은_역의_다른_호선_ID를_보내도_대표_역으로_저장한다() throws Exception {
		updateMyInfo("""
			{"homeStationId":%d}""".formatted(gangnamSinbundang))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.homeStation.stationId").value(gangnam2));

		// 응답은 어느 호선 ID든 묶음의 대표 ID를 보여주므로, 저장된 값을 직접 확인한다
		assertThat(jdbcTemplate.queryForObject("SELECT home_station_id FROM users WHERE id = ?", Long.class,
			user.userId())).isEqualTo(gangnam2);
	}

	@Test
	void 근처역과_직접_입력은_null을_보내면_지운다() throws Exception {
		updateMyInfo("""
			{"homeStationId":%d,"dietTags":["VEGAN"],"dietNote":"오이"}""".formatted(yeoksam))
			.andExpect(status().isOk());

		updateMyInfo("""
			{"homeStationId":null,"dietTags":[],"dietNote":null}""").andExpect(status().isOk());

		getMyInfo()
			.andExpect(jsonPath("$.data.homeStation").doesNotExist())
			.andExpect(jsonPath("$.data.dietTags", empty()))
			.andExpect(jsonPath("$.data.dietNote").doesNotExist());
	}

	@Test
	void 직접_입력은_빈_문자열이어도_지운다() throws Exception {
		updateMyInfo("""
			{"dietNote":"오이"}""").andExpect(status().isOk());

		updateMyInfo("""
			{"dietNote":"   "}""").andExpect(status().isOk());

		getMyInfo().andExpect(jsonPath("$.data.dietNote").doesNotExist());
	}

	@Test
	void 없는_역이면_404이고_아무것도_바꾸지_않는다() throws Exception {
		updateMyInfo("""
			{"name":"김과장","homeStationId":999999,"drinks":false}""")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("TRANSIT_404_1"));

		getMyInfo()
			.andExpect(jsonPath("$.data.name").value("박대리"))
			.andExpect(jsonPath("$.data.drinks").value(true));
	}

	@Test
	void 이름은_지울_수_없다() throws Exception {
		updateMyInfo("""
			{"name":"   "}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("이름을 입력하세요."));
		updateMyInfo("""
			{"name":"%s"}""".formatted("가".repeat(21)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("이름은 20자 이하로 입력하세요."));

		// null은 보내지 않은 것과 같다
		updateMyInfo("""
			{"name":null}""").andExpect(status().isOk());
		getMyInfo().andExpect(jsonPath("$.data.name").value("박대리"));
	}

	@Test
	void 모르는_음식_코드나_긴_직접_입력은_400이다() throws Exception {
		updateMyInfo("""
			{"dietTags":["CHOCOLATE"]}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));
		updateMyInfo("""
			{"dietNote":"%s"}""".formatted("가".repeat(101)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("못 먹는 음식 직접 입력은 100자 이하로 입력하세요."));
	}

	@Test
	void 회사_주소를_보내면_바꾸고_새_주소의_좌표를_저장한다() throws Exception {
		jdbcTemplate.update("""
			UPDATE users SET office_road_address = '서울특별시 강남구 테헤란로 152',
			  office_location = ST_SetSRID(ST_MakePoint(127.03, 37.50), 4326)::geography
			WHERE id = ?""", user.userId());

		updateMyInfo("""
			{"officeRoadAddress":" 경기도 성남시 분당구 정자일로 74 ","officeAddressKey":"%s"}""".formatted(
			TestAddresses.JEONGJA_KEY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.officeRoadAddress").value("경기도 성남시 분당구 정자일로 74"))
			.andExpect(jsonPath("$.data.officeAddressKey").value(TestAddresses.JEONGJA_KEY));

		getMyInfo().andExpect(jsonPath("$.data.officeRoadAddress").value("경기도 성남시 분당구 정자일로 74"));
		// 예전 주소(강남, 위도 37.50)의 좌표가 남지 않고 정자동(위도 37.3대) 좌표로 바뀐다
		Map<String, Object> row = jdbcTemplate.queryForMap("""
			SELECT office_address_key, ST_Y(office_location::geometry) AS lat FROM users WHERE id = ?""",
			user.userId());
		assertThat(row).containsEntry("office_address_key", TestAddresses.JEONGJA_KEY);
		assertThat((Double) row.get("lat")).isBetween(37.3, 37.45);
	}

	@Test
	void 회사_주소를_보내지_않으면_그대로다() throws Exception {
		jdbcTemplate.update("UPDATE users SET office_road_address = '서울특별시 강남구 테헤란로 152' WHERE id = ?",
			user.userId());

		updateMyInfo("""
			{"drinks":false}""").andExpect(status().isOk());
		updateMyInfo("""
			{"officeRoadAddress":null}""").andExpect(status().isOk());

		getMyInfo().andExpect(jsonPath("$.data.officeRoadAddress").value("서울특별시 강남구 테헤란로 152"));
	}

	@Test
	void 회사_주소는_지울_수_없다() throws Exception {
		updateMyInfo("""
			{"officeRoadAddress":"   ","officeAddressKey":"1168010100-116803122010-0-152-0"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회사 주소를 입력하세요."));
		updateMyInfo("""
			{"officeRoadAddress":"%s","officeAddressKey":"1168010100-116803122010-0-152-0"}""".formatted("가".repeat(201)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회사 주소는 200자 이하여야 합니다."));

		getMyInfo().andExpect(jsonPath("$.data.officeRoadAddress").doesNotExist());
	}

	@Test
	void 내_정보의_회사와_술_여부를_바꿔도_이미_참여한_회식의_값은_그대로다() throws Exception {
		mockMvc.perform(post("/api/rooms")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"type":"FLASH","title":"번개","officeRoadAddress":"서울특별시 강남구 테헤란로 152","officeAddressKey":"1168010100-116803122010-0-152-0",
					 "startTime":"19:00","duration":"TWO_HOURS"}"""))
			.andExpect(status().isCreated());

		updateMyInfo("""
			{"officeRoadAddress":"경기도 성남시 분당구 정자일로 74","officeAddressKey":"1168010100-116803122010-0-152-0","drinks":false}""").andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForMap("SELECT office_road_address, drinks FROM room_members WHERE user_id = ?",
			user.userId()))
			.containsEntry("office_road_address", "서울특별시 강남구 테헤란로 152")
			.containsEntry("drinks", true);
	}

	@Test
	void 다른_사용자의_정보는_바뀌지_않는다() throws Exception {
		CreateUserResponse other = userService.create(new CreateUserRequest("이사원", null, null, null, null, null, null, null, null), "JUnit");

		updateMyInfo("""
			{"homeStationId":%d}""".formatted(yeoksam)).andExpect(status().isOk());

		mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + other.token()))
			.andExpect(jsonPath("$.data.name").value("이사원"))
			.andExpect(jsonPath("$.data.homeStation").doesNotExist());
	}

	private ResultActions getMyInfo() throws Exception {
		return mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token()));
	}

	private ResultActions updateMyInfo(String json) throws Exception {
		return mockMvc.perform(patch("/api/users/me")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private long station(String name, String line) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES (?, ?, 'SEOUL', ST_SetSRID(ST_MakePoint(127.0, 37.5), 4326)::geography)
			RETURNING id""", Long.class, name, line);
	}
}
