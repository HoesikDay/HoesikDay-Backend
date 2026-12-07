package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.room.repository.RoomRepository;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** 회식 만들기 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CreateRoomControllerTest {

	private static final String OFFICIAL_ROOM = """
		{"type":"OFFICIAL","title":" 12월 팀 회식 ","officeRoadAddress":" 서울특별시 강남구 테헤란로 152 ","officeAddressKey":"1168010100-116803122010-0-152-0",
		 "startTime":"19:00","duration":"SECOND_ROUND","budgetPerPerson":40000}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	@Autowired
	private RoomRepository roomRepository;

	private CreateUserResponse host;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
	}

	@Test
	void 회식을_만들면_방장으로_참여하고_초대_코드를_돌려준다() throws Exception {
		MvcResult result = createRoom(host.token(), OFFICIAL_ROOM)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.roomId").isNumber())
			.andExpect(jsonPath("$.data.code").value(matchesPattern("[A-Z2-9]{8}")))
			.andReturn();
		long roomId = ((Number) JsonPath.read(result.getResponse().getContentAsString(),
			"$.data.roomId")).longValue();

		Map<String, Object> room = jdbcTemplate.queryForMap("SELECT * FROM rooms WHERE id = ?", roomId);
		assertThat(room)
			.containsEntry("host_user_id", host.userId())
			.containsEntry("type", "OFFICIAL")
			.containsEntry("title", "12월 팀 회식")
			.containsEntry("status", "VOTING")
			.containsEntry("office_road_address", "서울특별시 강남구 테헤란로 152")
			.containsEntry("duration", "SECOND_ROUND")
			.containsEntry("budget_per_person", 40000)
			.containsEntry("office_address_key", TestAddresses.GANGNAM_KEY);
		assertThat(room.get("office_location")).isNotNull();
		assertThat(room.get("time_start")).hasToString("19:00:00");

		Map<String, Object> member = jdbcTemplate.queryForMap("SELECT * FROM room_members WHERE room_id = ?", roomId);
		assertThat(member)
			.containsEntry("user_id", host.userId())
			.containsEntry("role", "HOST")
			.containsEntry("required", false)
			.containsEntry("office_road_address", "서울특별시 강남구 테헤란로 152")
			.containsEntry("office_address_key", TestAddresses.GANGNAM_KEY)
			.containsEntry("drinks", true);
	}

	@Test
	void 내_정보_회사가_비어_있을_때만_회식_회사로_채운다() throws Exception {
		createRoom(host.token(), OFFICIAL_ROOM).andExpect(status().isCreated());
		assertThat(officeOf(host.userId())).isEqualTo("서울특별시 강남구 테헤란로 152");

		// 다른 회사로 회식을 또 만들어도 내 정보 회사는 그대로다
		createRoom(host.token(), OFFICIAL_ROOM.replace("테헤란로 152", "판교역로 10")).andExpect(status().isCreated());
		assertThat(officeOf(host.userId())).isEqualTo("서울특별시 강남구 테헤란로 152");
		assertThat(jdbcTemplate.queryForList("SELECT office_road_address FROM rooms ORDER BY id", String.class))
			.containsExactly("서울특별시 강남구 테헤란로 152", "서울특별시 강남구 판교역로 10");
	}

	@Test
	void 술_여부를_보내지_않으면_내_정보의_음주_여부를_이_회식의_값으로_쓴다() throws Exception {
		jdbcTemplate.update("UPDATE users SET drinks = false WHERE id = ?", host.userId());

		createRoom(host.token(), OFFICIAL_ROOM).andExpect(status().isCreated());

		assertThat(jdbcTemplate.queryForObject("SELECT drinks FROM room_members", Boolean.class)).isFalse();
	}

	@Test
	void 술_여부는_이_회식에만_저장하고_내_정보는_바꾸지_않는다() throws Exception {
		createRoom(host.token(), OFFICIAL_ROOM.replace("\"budgetPerPerson\":40000",
			"\"budgetPerPerson\":40000,\"drinks\":false")).andExpect(status().isCreated());

		assertThat(jdbcTemplate.queryForObject("SELECT drinks FROM room_members", Boolean.class)).isFalse();
		assertThat(jdbcTemplate.queryForObject("SELECT drinks FROM users WHERE id = ?", Boolean.class,
			host.userId())).isTrue();
	}

	@Test
	void 번개_회식은_예산을_저장하지_않는다() throws Exception {
		createRoom(host.token(), OFFICIAL_ROOM.replace("OFFICIAL", "FLASH")).andExpect(status().isCreated());

		assertThat(jdbcTemplate.queryForObject("SELECT budget_per_person FROM rooms", Integer.class)).isNull();
	}

	@Test
	void 예산은_빼도_된다() throws Exception {
		createRoom(host.token(), OFFICIAL_ROOM.replace(",\"budgetPerPerson\":40000", ""))
			.andExpect(status().isCreated());

		assertThat(jdbcTemplate.queryForObject("SELECT budget_per_person FROM rooms", Integer.class)).isNull();
	}

	@Test
	void 토큰이_없으면_만들_수_없다() throws Exception {
		mockMvc.perform(post("/api/rooms").contentType(MediaType.APPLICATION_JSON).content(OFFICIAL_ROOM))
			.andExpect(status().isUnauthorized());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM rooms", Long.class)).isZero();
	}

	@Test
	void 입력값이_잘못되면_400이고_만들지_않는다() throws Exception {
		createRoom(host.token(), OFFICIAL_ROOM.replace("\"type\":\"OFFICIAL\",", ""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회식 종류를 고르세요."));
		createRoom(host.token(), OFFICIAL_ROOM.replace(" 12월 팀 회식 ", "   "))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회식 이름을 입력하세요."));
		createRoom(host.token(), OFFICIAL_ROOM.replace(" 12월 팀 회식 ", "가".repeat(31)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회식 이름은 30자 이하로 입력하세요."));
		createRoom(host.token(), OFFICIAL_ROOM.replace("\"budgetPerPerson\":40000", "\"budgetPerPerson\":0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("예산은 0보다 커야 합니다."));
		createRoom(host.token(), OFFICIAL_ROOM.replace("SECOND_ROUND", "FOREVER"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));
		createRoom(host.token(), OFFICIAL_ROOM.replace("19:00", "25:00"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM rooms", Long.class)).isZero();
	}

	@Test
	void 초대_코드_중복_확인은_삭제한_회식도_포함한다() throws Exception {
		createRoom(host.token(), OFFICIAL_ROOM).andExpect(status().isCreated());
		String code = jdbcTemplate.queryForObject("SELECT code FROM rooms", String.class);
		jdbcTemplate.update("UPDATE rooms SET deleted_at = now()");

		assertThat(roomRepository.existsByCodeIncludingDeleted(code)).isTrue();
		assertThat(roomRepository.existsByCodeIncludingDeleted("ZZZZZZZZ")).isFalse();
	}

	private String officeOf(Long userId) {
		return jdbcTemplate.queryForObject("SELECT office_road_address FROM users WHERE id = ?", String.class, userId);
	}

	private ResultActions createRoom(String token, String json) throws Exception {
		return mockMvc.perform(post("/api/rooms")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}
}
