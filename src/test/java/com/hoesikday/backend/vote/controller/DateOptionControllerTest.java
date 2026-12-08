package com.hoesikday.backend.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** 날짜 후보 추가·삭제·목록 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DateOptionControllerTest {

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

	private CreateUserResponse host;
	private CreateUserResponse guest;
	private CreateUserResponse outsider;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		guest = userService.create(new CreateUserRequest("김팀장", null, null, null, null, null, null, null, null), "JUnit");
		outsider = userService.create(new CreateUserRequest("이과장", null, null, null, null, null, null, null, null), "JUnit");
	}

	@Test
	void 처음에는_후보가_없고_투표_인원과_권한을_알려준다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);

		list(host.token(), room.roomId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.anonymous").value(false))
			.andExpect(jsonPath("$.data.canManageOptions").value(true))
			.andExpect(jsonPath("$.data.canVote").value(true))
			.andExpect(jsonPath("$.data.voterCount").value(2))
			.andExpect(jsonPath("$.data.options.length()").value(0));
		list(guest.token(), room.roomId()).andExpect(jsonPath("$.data.canManageOptions").value(false));
	}

	@Test
	void 공식_회식은_방장이_후보를_추가하고_날짜_빠른_순으로_보인다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);

		add(host.token(), room.roomId(), TODAY.plusDays(10)).andExpect(status().isCreated());
		add(host.token(), room.roomId(), TODAY)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.options[*].date", contains(TODAY.toString(), TODAY.plusDays(10).toString())))
			.andExpect(jsonPath("$.data.options[0].confirmed").value(false))
			.andExpect(jsonPath("$.data.options[0].yesCount").value(0))
			.andExpect(jsonPath("$.data.options[0].noResponseCount").value(2))
			.andExpect(jsonPath("$.data.options[0].myAnswer").doesNotExist());
	}

	@Test
	void 공식_회식에서_일반_참여자는_후보를_추가하거나_삭제할_수_없다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long optionId = addAndGetId(host.token(), room.roomId(), TODAY.plusDays(3));

		add(guest.token(), room.roomId(), TODAY.plusDays(4))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		remove(guest.token(), room.roomId(), optionId)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		assertThat(activeOptionCount()).isEqualTo(1);
	}

	@Test
	void 번개는_참여자_누구나_후보를_추가하고_삭제할_수_있다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);

		list(guest.token(), room.roomId()).andExpect(jsonPath("$.data.canManageOptions").value(true));
		long optionId = addAndGetId(guest.token(), room.roomId(), TODAY.plusDays(1));
		remove(guest.token(), room.roomId(), optionId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.options.length()").value(0));
	}

	@Test
	void 지난_날짜는_추가할_수_없고_날짜가_없으면_400이다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);

		add(host.token(), room.roomId(), TODAY.minusDays(1))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VOTE_400_1"));
		mockMvc.perform(post("/api/rooms/{roomId}/date-options", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("날짜를 보내세요."));
		assertThat(activeOptionCount()).isZero();
	}

	@Test
	void 같은_날짜는_409이고_삭제한_날짜는_다시_추가할_수_있다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long optionId = addAndGetId(host.token(), room.roomId(), TODAY.plusDays(5));

		add(host.token(), room.roomId(), TODAY.plusDays(5))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_1"));

		remove(host.token(), room.roomId(), optionId).andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("SELECT deleted_at IS NOT NULL FROM date_options WHERE id = ?",
			Boolean.class, optionId)).isTrue();
		add(host.token(), room.roomId(), TODAY.plusDays(5))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.options.length()").value(1));
	}

	@Test
	void 확정된_회식의_날짜는_삭제할_수_없다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long optionId = addAndGetId(host.token(), room.roomId(), TODAY.plusDays(7));
		jdbcTemplate.update("UPDATE rooms SET confirmed_date_option_id = ? WHERE id = ?", optionId, room.roomId());

		list(host.token(), room.roomId()).andExpect(jsonPath("$.data.options[0].confirmed").value(true));
		remove(host.token(), room.roomId(), optionId)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_6"));
		assertThat(activeOptionCount()).isEqualTo(1);
	}

	@Test
	void 없는_후보나_다른_회식의_후보나_이미_삭제한_후보는_404다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		CreateRoomResponse other = createRoom(RoomType.OFFICIAL);
		long otherOptionId = addAndGetId(host.token(), other.roomId(), TODAY.plusDays(2));
		long optionId = addAndGetId(host.token(), room.roomId(), TODAY.plusDays(2));

		remove(host.token(), room.roomId(), otherOptionId)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("VOTE_404_1"));
		remove(host.token(), room.roomId(), 999_999L).andExpect(status().isNotFound());
		remove(host.token(), room.roomId(), optionId).andExpect(status().isOk());
		remove(host.token(), room.roomId(), optionId)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("VOTE_404_1"));
	}

	@Test
	void 참여자가_아니면_404이고_토큰이_없으면_401이다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);

		list(outsider.token(), room.roomId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		add(outsider.token(), room.roomId(), TODAY.plusDays(1)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/rooms/{roomId}/date-options", room.roomId()))
			.andExpect(status().isUnauthorized());
	}

	private CreateRoomResponse createRoom(RoomType type) {
		CreateRoomResponse room = roomService.create(host.userId(), new CreateRoomRequest(type, "송년회", OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		return room;
	}

	private long activeOptionCount() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM date_options WHERE deleted_at IS NULL", Long.class);
	}

	private long addAndGetId(String token, Long roomId, LocalDate date) throws Exception {
		add(token, roomId, date).andExpect(status().isCreated());
		return jdbcTemplate.queryForObject(
			"SELECT id FROM date_options WHERE room_id = ? AND date = ? AND deleted_at IS NULL",
			Long.class, roomId, date);
	}

	private ResultActions list(String token, Long roomId) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/date-options", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions add(String token, Long roomId, LocalDate date) throws Exception {
		return mockMvc.perform(post("/api/rooms/{roomId}/date-options", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"date\":\"%s\"}".formatted(date)));
	}

	private ResultActions remove(String token, Long roomId, Long dateOptionId) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/date-options/{dateOptionId}", roomId, dateOptionId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
