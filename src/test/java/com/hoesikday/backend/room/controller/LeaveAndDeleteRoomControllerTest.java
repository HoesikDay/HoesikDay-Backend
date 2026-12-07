package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 회식방 나가기·회식 삭제 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LeaveAndDeleteRoomControllerTest {

	private static final String OFFICE = "서울특별시 강남구 테헤란로 28";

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
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회", OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
	}

	@Test
	void 나가면_목록과_상세와_인원에서_빠지고_초대_링크로_다시_참여할_수_있다() throws Exception {
		leave(guest.token(), room.roomId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		assertThat(jdbcTemplate.queryForObject("SELECT left_at IS NOT NULL FROM room_members WHERE user_id = ?",
			Boolean.class, guest.userId())).isTrue();
		authGet(guest.token(), "/api/rooms").andExpect(jsonPath("$.data.length()").value(0));
		authGet(guest.token(), "/api/rooms/" + room.roomId()).andExpect(status().isNotFound());
		authGet(host.token(), "/api/rooms/" + room.roomId()).andExpect(jsonPath("$.data.memberCount").value(1));

		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		authGet(guest.token(), "/api/rooms/" + room.roomId()).andExpect(status().isOk());
	}

	@Test
	void 방장은_나갈_수_없다() throws Exception {
		leave(host.token(), room.roomId())
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_1"))
			.andExpect(jsonPath("$.message").value("방장은 회식에서 나갈 수 없습니다. 회식을 삭제하세요."));

		assertThat(jdbcTemplate.queryForObject("SELECT left_at IS NULL FROM room_members WHERE user_id = ?",
			Boolean.class, host.userId())).isTrue();
	}

	@Test
	void 참여_중이_아니면_나가기는_404다() throws Exception {
		leave(outsider.token(), room.roomId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		leave(guest.token(), 999_999L).andExpect(status().isNotFound());

		leave(guest.token(), room.roomId()).andExpect(status().isOk());
		// 이미 나갔으면 참여 중이 아니다
		leave(guest.token(), room.roomId()).andExpect(status().isNotFound());
	}

	@Test
	void 방장이_삭제하면_모든_멤버의_목록에서_사라지고_초대_링크와_상세는_404다() throws Exception {
		deleteRoom(host.token(), room.roomId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));

		assertThat(jdbcTemplate.queryForObject("SELECT deleted_at IS NOT NULL FROM rooms WHERE id = ?",
			Boolean.class, room.roomId())).isTrue();
		authGet(host.token(), "/api/rooms").andExpect(jsonPath("$.data.length()").value(0));
		authGet(guest.token(), "/api/rooms").andExpect(jsonPath("$.data.length()").value(0));
		authGet(guest.token(), "/api/rooms/" + room.roomId()).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/rooms/invite/{code}", room.code()))
			.andExpect(status().isNotFound());
		// 이미 삭제했으면 404
		deleteRoom(host.token(), room.roomId()).andExpect(status().isNotFound());
	}

	@Test
	void 일반_참여자는_삭제할_수_없고_참여자가_아니면_404다() throws Exception {
		deleteRoom(guest.token(), room.roomId())
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		deleteRoom(outsider.token(), room.roomId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));

		assertThat(jdbcTemplate.queryForObject("SELECT deleted_at IS NULL FROM rooms WHERE id = ?",
			Boolean.class, room.roomId())).isTrue();
	}

	@Test
	void 토큰이_없으면_나가기와_삭제를_할_수_없다() throws Exception {
		mockMvc.perform(delete("/api/rooms/{roomId}/members/me", room.roomId())).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/rooms/{roomId}", room.roomId())).andExpect(status().isUnauthorized());
	}

	private ResultActions leave(String token, Long roomId) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/members/me", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions deleteRoom(String token, Long roomId) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions authGet(String token, String path) throws Exception {
		return mockMvc.perform(get(path)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
