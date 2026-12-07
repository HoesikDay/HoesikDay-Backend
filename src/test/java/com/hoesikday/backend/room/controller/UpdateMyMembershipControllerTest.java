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

/** 이 회식의 내 정보(회사·술·참석) 변경 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UpdateMyMembershipControllerTest {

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
	private CreateRoomResponse room;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		guest = userService.create(new CreateUserRequest("김팀장", null, null, null, null, null, null, null, null), "JUnit");
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회", GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));
	}

	@Test
	void 참여하면_기본은_참석이다() throws Exception {
		assertThat(jdbcTemplate.queryForList("SELECT status FROM room_members ORDER BY id", String.class))
			.containsExactly("YES", "YES");
		getRoom(guest.token())
			.andExpect(jsonPath("$.data.members[*].attending", contains(true, true)))
			.andExpect(jsonPath("$.data.me.attending").value(true));
	}

	@Test
	void 회사_술_참석을_바꾸면_이_회식에만_저장하고_내_정보는_그대로다() throws Exception {
		updateMe(guest.token(), """
			{"officeRoadAddress":" %s ","officeAddressKey":"1168010100-116803122010-0-152-0","drinks":false,"attending":false}""".formatted(PANGYO_OFFICE))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.me.officeRoadAddress").value(PANGYO_OFFICE))
			.andExpect(jsonPath("$.data.me.officeArea").value("성남시 분당구"))
			.andExpect(jsonPath("$.data.me.drinks").value(false))
			.andExpect(jsonPath("$.data.me.attending").value(false))
			// 다른 멤버에게도 불참·술 안 마셔요로 보인다
			.andExpect(jsonPath("$.data.members[1].attending").value(false))
			.andExpect(jsonPath("$.data.members[1].drinks").value(false));

		assertThat(memberRow(guest.userId()))
			.containsEntry("office_road_address", PANGYO_OFFICE)
			.containsEntry("drinks", false)
			.containsEntry("status", "NO");
		// 내 정보: 회사는 처음 참여한 회식의 강남 그대로, 음주 여부도 그대로
		assertThat(jdbcTemplate.queryForMap("SELECT office_road_address, drinks FROM users WHERE id = ?",
			guest.userId()))
			.containsEntry("office_road_address", GANGNAM_OFFICE)
			.containsEntry("drinks", true);
	}

	@Test
	void 보내지_않은_항목은_그대로_두고_불참을_다시_참석으로_바꿀_수_있다() throws Exception {
		updateMe(guest.token(), """
			{"attending":false}""").andExpect(status().isOk());
		updateMe(guest.token(), """
			{"drinks":false}""")
			.andExpect(jsonPath("$.data.me.attending").value(false))
			.andExpect(jsonPath("$.data.me.officeRoadAddress").value(GANGNAM_OFFICE));

		updateMe(guest.token(), """
			{"attending":true}""")
			.andExpect(jsonPath("$.data.me.attending").value(true))
			.andExpect(jsonPath("$.data.me.drinks").value(false));
	}

	@Test
	void 방장도_자기_회사_술_참석을_바꾼다() throws Exception {
		updateMe(host.token(), """
			{"attending":false}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.members[0].host").value(true))
			.andExpect(jsonPath("$.data.members[0].attending").value(false));
		assertThat(memberRow(guest.userId())).containsEntry("status", "YES");
	}

	@Test
	void 예전에_비어_있던_참석_값은_참석으로_본다() throws Exception {
		jdbcTemplate.update("UPDATE room_members SET status = NULL WHERE user_id = ?", guest.userId());

		getRoom(guest.token()).andExpect(jsonPath("$.data.me.attending").value(true));
	}

	@Test
	void 나갔다가_다시_참여하면_참석으로_돌아온다() throws Exception {
		updateMe(guest.token(), """
			{"attending":false}""").andExpect(status().isOk());
		roomService.leave(guest.userId(), room.roomId());
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));

		assertThat(memberRow(guest.userId())).containsEntry("status", "YES");
	}

	@Test
	void 회사가_비어_있으면_400이고_참여_중이_아니면_404다() throws Exception {
		updateMe(guest.token(), """
			{"officeRoadAddress":"  ","officeAddressKey":"1168010100-116803122010-0-152-0"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회사 주소를 입력하세요."));
		assertThat(memberRow(guest.userId())).containsEntry("office_road_address", GANGNAM_OFFICE);

		CreateUserResponse outsider = userService.create(new CreateUserRequest("이과장", null, null, null, null, null, null, null, null),
			"JUnit");
		updateMe(outsider.token(), """
			{"drinks":false}""")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
	}

	private Map<String, Object> memberRow(Long userId) {
		return jdbcTemplate.queryForMap("SELECT * FROM room_members WHERE room_id = ? AND user_id = ?",
			room.roomId(), userId);
	}

	private ResultActions getRoom(String token) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions updateMe(String token, String json) throws Exception {
		return mockMvc.perform(patch("/api/rooms/{roomId}/members/me", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}
}
