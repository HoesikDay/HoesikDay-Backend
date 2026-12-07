package com.hoesikday.backend.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.entity.VoteAnswer;
import com.hoesikday.backend.vote.service.DateVoteService;
import java.time.LocalDate;
import java.time.LocalTime;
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

/** 회식 설정의 "안 돼요" 익명 토글과 회식방 나가기 시 날짜 투표 삭제를 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AnonymousAndLeaveVoteTest {

	private static final String OFFICE = "서울특별시 강남구 테헤란로 28";
	private static final LocalDate TODAY = LocalDate.now(TimeConfig.KOREA);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	@Autowired
	private RoomService roomService;

	@Autowired
	private DateVoteService dateVoteService;

	private CreateUserResponse host;
	private CreateUserResponse guest;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		guest = userService.create(new CreateUserRequest("김팀장", null, null, null, null, null, null, null, null), "JUnit");
	}

	@Test
	void 방장이_회식_설정에서_익명을_켜고_끄면_상세와_날짜_투표에_반영된다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long option = addOption(room, host);
		dateVoteService.vote(guest.userId(), room.roomId(), option, VoteAnswer.NO);

		authGet(host.token(), "/api/rooms/" + room.roomId()).andExpect(jsonPath("$.data.anonymous").value(false));

		updateRoom(host.token(), room, "{\"anonymous\":true}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.anonymous").value(true));
		authGet(host.token(), "/api/rooms/%d/date-options".formatted(room.roomId()))
			.andExpect(jsonPath("$.data.anonymous").value(true))
			.andExpect(jsonPath("$.data.options[0].noCount").value(1))
			.andExpect(jsonPath("$.data.options[0].noMembers", empty()));

		updateRoom(host.token(), room, "{\"anonymous\":false}")
			.andExpect(jsonPath("$.data.anonymous").value(false));
		authGet(host.token(), "/api/rooms/%d/date-options".formatted(room.roomId()))
			.andExpect(jsonPath("$.data.options[0].noMembers[0].name").value("김팀장"));
	}

	@Test
	void 일반_참여자는_익명을_바꿀_수_없고_번개는_익명을_저장하지_않는다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		updateRoom(guest.token(), room, "{\"anonymous\":true}")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));

		CreateRoomResponse flash = createRoom(RoomType.FLASH);
		updateRoom(host.token(), flash, "{\"anonymous\":true}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.anonymous").value(false));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM rooms WHERE anonymous", Long.class)).isZero();
	}

	@Test
	void 나가면_이_회식의_내_날짜_투표만_지우고_내가_추가한_후보는_남는다() throws Exception {
		CreateRoomResponse flash = createRoom(RoomType.FLASH);
		CreateRoomResponse other = createRoom(RoomType.FLASH);
		long guestOption = addOption(flash, guest);
		long hostOption = addOption(flash, host);
		long otherOption = addOption(other, guest);
		dateVoteService.vote(guest.userId(), flash.roomId(), guestOption, VoteAnswer.YES);
		dateVoteService.vote(guest.userId(), flash.roomId(), hostOption, VoteAnswer.NO);
		dateVoteService.vote(host.userId(), flash.roomId(), guestOption, VoteAnswer.YES);
		dateVoteService.vote(guest.userId(), other.roomId(), otherOption, VoteAnswer.MAYBE);

		leave(guest.token(), flash).andExpect(status().isOk());

		// 나간 회식의 내 투표 2개만 지워지고, 방장의 투표와 다른 회식의 내 투표는 남는다
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM date_votes", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM date_options WHERE deleted_at IS NULL AND room_id = ?", Long.class, flash.roomId()))
			.isEqualTo(2);

		// 다시 참여하면 투표는 처음부터
		roomService.join(guest.userId(), flash.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		authGet(guest.token(), "/api/rooms/%d/date-options".formatted(flash.roomId()))
			.andExpect(jsonPath("$.data.options[0].myAnswer").doesNotExist())
			.andExpect(jsonPath("$.data.options[1].myAnswer").doesNotExist())
			.andExpect(jsonPath("$.data.options[0].yesCount").value(1));
	}

	private CreateRoomResponse createRoom(RoomType type) {
		CreateRoomResponse room = roomService.create(host.userId(), new CreateRoomRequest(type, "송년회", OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		return room;
	}

	/** 내일부터 하루씩 뒤의 날짜를 후보로 추가하고 ID를 돌려준다 */
	private long addOption(CreateRoomResponse room, CreateUserResponse by) {
		long count = jdbcTemplate.queryForObject("SELECT count(*) FROM date_options WHERE room_id = ?", Long.class,
			room.roomId());
		LocalDate date = TODAY.plusDays(count + 1);
		dateVoteService.addDateOption(by.userId(), room.roomId(), date);
		return jdbcTemplate.queryForObject("SELECT id FROM date_options WHERE room_id = ? AND date = ?", Long.class,
			room.roomId(), date);
	}

	private ResultActions updateRoom(String token, CreateRoomResponse room, String json) throws Exception {
		return mockMvc.perform(patch("/api/rooms/{roomId}", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private ResultActions leave(String token, CreateRoomResponse room) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/members/me", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions authGet(String token, String path) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
