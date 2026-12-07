package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import java.time.LocalTime;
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

/** 회식 설정 변경·필수 멤버 지정 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UpdateRoomControllerTest {

	private static final String GANGNAM_OFFICE = "서울특별시 강남구 테헤란로 28";
	private static final String PANGYO_OFFICE = "경기도 성남시 분당구 판교역로 166";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	@Autowired
	private RoomService roomService;

	private CreateUserResponse host;
	private CreateUserResponse guest;
	private CreateUserResponse outsider;
	private CreateRoomResponse room;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		guest = userService.create(new CreateUserRequest("김팀장", null, null, null, null, null, null, null, null), "JUnit");
		outsider = userService.create(new CreateUserRequest("이과장", null, null, null, null, null, null, null, null), "JUnit");
		room = createRoom(RoomType.OFFICIAL);
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));
	}

	@Test
	void 보낸_항목을_모두_바꾸고_바뀐_회식_상세를_돌려준다() throws Exception {
		update(host.token(), room.roomId(), """
			{"title":" 송년회 2차 ","officeRoadAddress":"%s","officeAddressKey":"1168010100-116803122010-0-152-0","startTime":"20:00","duration":"SECOND_ROUND",
			 "budgetPerPerson":30000}""".formatted(PANGYO_OFFICE))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("송년회 2차"))
			.andExpect(jsonPath("$.data.startTime").value("20:00"))
			.andExpect(jsonPath("$.data.endTime").value("00:00"))
			.andExpect(jsonPath("$.data.duration").value("SECOND_ROUND"))
			.andExpect(jsonPath("$.data.budgetPerPerson").value(30000));

		assertThat(roomRow()).containsEntry("office_road_address", PANGYO_OFFICE);
	}

	@Test
	void 보내지_않은_항목은_그대로_둔다() throws Exception {
		update(host.token(), room.roomId(), """
			{"startTime":"19:30"}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("송년회"))
			.andExpect(jsonPath("$.data.startTime").value("19:30"))
			.andExpect(jsonPath("$.data.duration").value("TWO_HOURS"))
			.andExpect(jsonPath("$.data.budgetPerPerson").value(50000));
		assertThat(roomRow()).containsEntry("office_road_address", GANGNAM_OFFICE);
	}

	@Test
	void 예산은_null을_보내면_지우고_번개_회식은_예산을_저장하지_않는다() throws Exception {
		update(host.token(), room.roomId(), """
			{"budgetPerPerson":null}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.budgetPerPerson").doesNotExist());

		CreateRoomResponse flash = createRoom(RoomType.FLASH);
		update(host.token(), flash.roomId(), """
			{"budgetPerPerson":30000}""").andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("SELECT budget_per_person FROM rooms WHERE id = ?", Integer.class,
			flash.roomId())).isNull();
	}

	@Test
	void 회식_회사를_바꿔도_이미_참여한_멤버의_회사는_그대로이고_미리보기만_바뀐다() throws Exception {
		update(host.token(), room.roomId(), """
			{"officeRoadAddress":"%s","officeAddressKey":"1168010100-116803122010-0-152-0"}""".formatted(PANGYO_OFFICE)).andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForList("SELECT office_road_address FROM room_members ORDER BY id", String.class))
			.containsExactly(GANGNAM_OFFICE, GANGNAM_OFFICE);
		mockMvc.perform(get("/api/rooms/invite/{code}", room.code()))
			.andExpect(jsonPath("$.data.hostOfficeRoadAddress").value(PANGYO_OFFICE));
	}

	@Test
	void 입력값이_잘못되면_400이고_바꾸지_않는다() throws Exception {
		update(host.token(), room.roomId(), """
			{"title":"   "}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회식 이름을 입력하세요."));
		update(host.token(), room.roomId(), """
			{"officeRoadAddress":"","officeAddressKey":"1168010100-116803122010-0-152-0"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회사 주소를 입력하세요."));
		update(host.token(), room.roomId(), """
			{"budgetPerPerson":0}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("예산은 0보다 커야 합니다."));
		update(host.token(), room.roomId(), """
			{"duration":"FOREVER"}""").andExpect(status().isBadRequest());

		assertThat(roomRow())
			.containsEntry("title", "송년회")
			.containsEntry("budget_per_person", 50000);
	}

	@Test
	void 방장이_아니면_설정을_바꿀_수_없다() throws Exception {
		update(guest.token(), room.roomId(), """
			{"title":"몰래 바꾸기"}""")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		update(outsider.token(), room.roomId(), """
			{"title":"몰래 바꾸기"}""")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));

		assertThat(roomRow()).containsEntry("title", "송년회");
	}

	@Test
	void 방장은_멤버를_필수로_지정하고_해제할_수_있다() throws Exception {
		long guestMemberId = memberIdOf(guest.userId(), room.roomId());

		changeRequired(host.token(), room.roomId(), guestMemberId, true)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.members[*].required", contains(false, true)));

		changeRequired(host.token(), room.roomId(), guestMemberId, false)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.members[*].required", contains(false, false)));
	}

	@Test
	void 필수_지정은_방장만_공식_회식에서_이_회식_멤버에게만_할_수_있다() throws Exception {
		long guestMemberId = memberIdOf(guest.userId(), room.roomId());
		long hostMemberId = memberIdOf(host.userId(), room.roomId());

		changeRequired(guest.token(), room.roomId(), hostMemberId, true)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		changeRequired(outsider.token(), room.roomId(), guestMemberId, true)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));

		// 다른 회식의 멤버 ID
		CreateRoomResponse other = createRoom(RoomType.OFFICIAL);
		changeRequired(host.token(), room.roomId(), memberIdOf(host.userId(), other.roomId()), true)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404_1"));
		// 나간 멤버
		jdbcTemplate.update("UPDATE room_members SET left_at = now() WHERE id = ?", guestMemberId);
		changeRequired(host.token(), room.roomId(), guestMemberId, true)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404_1"));

		// 번개 회식
		CreateRoomResponse flash = createRoom(RoomType.FLASH);
		roomService.join(guest.userId(), flash.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));
		changeRequired(host.token(), flash.roomId(), memberIdOf(guest.userId(), flash.roomId()), true)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ROOM_400_1"));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_members WHERE required", Long.class))
			.isZero();
	}

	@Test
	void 필수_여부를_보내지_않으면_400이다() throws Exception {
		mockMvc.perform(patch("/api/rooms/{roomId}/members/{memberId}/required", room.roomId(),
				memberIdOf(guest.userId(), room.roomId()))
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("필수 여부를 보내세요."));
	}

	private CreateRoomResponse createRoom(RoomType type) {
		return roomService.create(host.userId(), new CreateRoomRequest(type, "송년회", GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, 50000, null));
	}

	private Map<String, Object> roomRow() {
		return jdbcTemplate.queryForMap("SELECT * FROM rooms WHERE id = ?", room.roomId());
	}

	private long memberIdOf(Long userId, Long roomId) {
		return jdbcTemplate.queryForObject("SELECT id FROM room_members WHERE user_id = ? AND room_id = ?",
			Long.class, userId, roomId);
	}

	private ResultActions update(String token, Long roomId, String json) throws Exception {
		return mockMvc.perform(patch("/api/rooms/{roomId}", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private ResultActions changeRequired(String token, Long roomId, Long memberId, boolean required)
		throws Exception {
		return mockMvc.perform(patch("/api/rooms/{roomId}/members/{memberId}/required", roomId, memberId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"required\":%s}".formatted(required)));
	}
}
