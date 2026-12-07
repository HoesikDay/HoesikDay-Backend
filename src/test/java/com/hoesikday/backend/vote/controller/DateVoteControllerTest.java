package com.hoesikday.backend.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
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

/** 날짜 투표(응답 저장·변경·취소, 집계·정렬·익명·불참, 미응답 멤버) API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DateVoteControllerTest {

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

	/** 방장 박대리, 멤버 김팀장·이과장 (참여 순서) */
	private CreateUserResponse host;
	private CreateUserResponse kim;
	private CreateUserResponse lee;
	private CreateRoomResponse room;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		kim = userService.create(new CreateUserRequest("김팀장", null, null, null, null, null, null, null, null), "JUnit");
		lee = userService.create(new CreateUserRequest("이과장", null, null, null, null, null, null, null, null), "JUnit");
		room = createRoom(RoomType.OFFICIAL);
	}

	@Test
	void 응답을_저장하고_바꾸면_한_행만_남고_현황에_반영된다() throws Exception {
		long option = addOption(room, TODAY.plusDays(3));

		vote(kim.token(), room, option, "YES")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.options[0].yesCount").value(1))
			.andExpect(jsonPath("$.data.options[0].noResponseCount").value(2))
			.andExpect(jsonPath("$.data.options[0].yesMembers[0].name").value("김팀장"))
			.andExpect(jsonPath("$.data.options[0].yesMembers[0].me").value(true))
			.andExpect(jsonPath("$.data.options[0].myAnswer").value("YES"));

		vote(kim.token(), room, option, "NO")
			.andExpect(jsonPath("$.data.options[0].yesCount").value(0))
			.andExpect(jsonPath("$.data.options[0].noCount").value(1))
			.andExpect(jsonPath("$.data.options[0].noMembers[0].name").value("김팀장"))
			.andExpect(jsonPath("$.data.options[0].myAnswer").value("NO"));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM date_votes", Long.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT answer FROM date_votes", String.class)).isEqualTo("NO");
		// 다른 사람에게는 me가 false로 보인다
		list(host.token(), room).andExpect(jsonPath("$.data.options[0].noMembers[0].me").value(false))
			.andExpect(jsonPath("$.data.options[0].myAnswer").doesNotExist());
	}

	@Test
	void 응답을_취소하면_미응답이_되고_다시_취소해도_성공이다() throws Exception {
		long option = addOption(room, TODAY.plusDays(3));
		vote(kim.token(), room, option, "MAYBE");

		cancel(kim.token(), room, option)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.options[0].maybeCount").value(0))
			.andExpect(jsonPath("$.data.options[0].noResponseCount").value(3))
			.andExpect(jsonPath("$.data.options[0].myAnswer").doesNotExist());
		cancel(kim.token(), room, option).andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM date_votes", Long.class)).isZero();
	}

	@Test
	void 돼요_많은_순_그다음_애매해요_적은_순_그다음_날짜_빠른_순으로_정렬한다() throws Exception {
		LocalDate d1 = TODAY.plusDays(1);
		LocalDate d2 = TODAY.plusDays(2);
		LocalDate d3 = TODAY.plusDays(3);
		LocalDate d4 = TODAY.plusDays(4);
		long o1 = addOption(room, d1);
		long o2 = addOption(room, d2);
		long o3 = addOption(room, d3);
		long o4 = addOption(room, d4);
		// 돼요: d4 2명, d1·d2·d3 1명씩. 애매해요: d1 1명, d2·d3 0명 → d4, d2, d3, d1
		vote(host.token(), room, o4, "YES");
		vote(kim.token(), room, o4, "YES");
		vote(host.token(), room, o1, "YES");
		vote(kim.token(), room, o1, "MAYBE");
		vote(host.token(), room, o2, "YES");
		vote(host.token(), room, o3, "YES");

		list(host.token(), room)
			.andExpect(jsonPath("$.data.options[*].date",
				contains(d4.toString(), d2.toString(), d3.toString(), d1.toString())));
	}

	@Test
	void 필수_멤버가_안_돼요면_표시하고_순서는_바꾸지_않는다() throws Exception {
		jdbcTemplate.update("UPDATE room_members SET required = true WHERE user_id = ?", kim.userId());
		LocalDate d1 = TODAY.plusDays(1);
		LocalDate d2 = TODAY.plusDays(2);
		long o1 = addOption(room, d1);
		long o2 = addOption(room, d2);
		vote(host.token(), room, o1, "YES");
		vote(lee.token(), room, o1, "YES");
		vote(kim.token(), room, o1, "NO");
		vote(host.token(), room, o2, "YES");

		list(host.token(), room)
			.andExpect(jsonPath("$.data.options[*].date", contains(d1.toString(), d2.toString())))
			.andExpect(jsonPath("$.data.options[0].requiredMemberUnavailable").value(true))
			.andExpect(jsonPath("$.data.options[0].noMembers[0].required").value(true))
			.andExpect(jsonPath("$.data.options[1].requiredMemberUnavailable").value(false));
	}

	@Test
	void 익명이면_애매해요와_안_돼요_이름을_숨기고_필수_멤버의_안_돼요만_보여준다() throws Exception {
		jdbcTemplate.update("UPDATE rooms SET anonymous = true WHERE id = ?", room.roomId());
		jdbcTemplate.update("UPDATE room_members SET required = true WHERE user_id = ?", kim.userId());
		long option = addOption(room, TODAY.plusDays(1));
		vote(host.token(), room, option, "YES");
		vote(kim.token(), room, option, "NO");
		vote(lee.token(), room, option, "MAYBE");

		list(lee.token(), room)
			.andExpect(jsonPath("$.data.anonymous").value(true))
			.andExpect(jsonPath("$.data.options[0].yesMembers[0].name").value("박대리"))
			.andExpect(jsonPath("$.data.options[0].maybeCount").value(1))
			.andExpect(jsonPath("$.data.options[0].maybeMembers", empty()))
			.andExpect(jsonPath("$.data.options[0].noCount").value(1))
			.andExpect(jsonPath("$.data.options[0].noMembers[0].name").value("김팀장"))
			.andExpect(jsonPath("$.data.options[0].myAnswer").value("MAYBE"));

		// 필수가 아닌 사람의 안 돼요는 이름이 빠진다
		jdbcTemplate.update("UPDATE room_members SET required = false WHERE user_id = ?", kim.userId());
		list(lee.token(), room)
			.andExpect(jsonPath("$.data.options[0].noCount").value(1))
			.andExpect(jsonPath("$.data.options[0].noMembers", empty()));
	}

	@Test
	void 번개는_익명_값이_있어도_익명이_아니다() throws Exception {
		CreateRoomResponse flash = createRoom(RoomType.FLASH);
		jdbcTemplate.update("UPDATE rooms SET anonymous = true WHERE id = ?", flash.roomId());
		long option = addOption(flash, TODAY.plusDays(1));
		vote(kim.token(), flash, option, "NO");

		list(host.token(), flash)
			.andExpect(jsonPath("$.data.anonymous").value(false))
			.andExpect(jsonPath("$.data.options[0].noMembers[0].name").value("김팀장"));
	}

	@Test
	void 불참_중에는_투표할_수_없고_예전_응답은_보관하되_집계에서_뺀다() throws Exception {
		long option = addOption(room, TODAY.plusDays(1));
		vote(kim.token(), room, option, "YES");
		roomService.updateMyMembership(kim.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, false));

		vote(kim.token(), room, option, "NO")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_3"));
		cancel(kim.token(), room, option)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_3"));
		list(kim.token(), room)
			.andExpect(jsonPath("$.data.canVote").value(false))
			.andExpect(jsonPath("$.data.voterCount").value(2))
			.andExpect(jsonPath("$.data.options[0].yesCount").value(0))
			.andExpect(jsonPath("$.data.options[0].noResponseCount").value(2))
			.andExpect(jsonPath("$.data.options[0].myAnswer").doesNotExist());
		assertThat(jdbcTemplate.queryForObject("SELECT answer FROM date_votes", String.class)).isEqualTo("YES");

		// 다시 참석하면 보관한 응답이 그대로 다시 집계된다
		roomService.updateMyMembership(kim.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, true));
		list(kim.token(), room)
			.andExpect(jsonPath("$.data.canVote").value(true))
			.andExpect(jsonPath("$.data.options[0].yesCount").value(1))
			.andExpect(jsonPath("$.data.options[0].myAnswer").value("YES"));
	}

	@Test
	void 미응답_멤버는_응답한_사람과_불참_멤버를_뺀다() throws Exception {
		long option = addOption(room, TODAY.plusDays(1));
		vote(host.token(), room, option, "YES");
		roomService.updateMyMembership(lee.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, false));

		mockMvc.perform(get("/api/rooms/{roomId}/date-options/{optionId}/non-voters", room.roomId(), option)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].name", contains("김팀장")))
			.andExpect(jsonPath("$.data[0].me").value(false));
	}

	@Test
	void 잘못된_응답이나_없는_후보는_거절한다() throws Exception {
		long option = addOption(room, TODAY.plusDays(1));
		CreateRoomResponse other = createRoom(RoomType.OFFICIAL);
		long otherOption = addOption(other, TODAY.plusDays(1));

		vote(kim.token(), room, option, "SOMETIMES").andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/rooms/{roomId}/date-options/{optionId}/votes/me", room.roomId(), option)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + kim.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("응답을 보내세요."));
		vote(kim.token(), room, otherOption, "YES")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("VOTE_404_1"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM date_votes", Long.class)).isZero();
	}

	private CreateRoomResponse createRoom(RoomType type) {
		CreateRoomResponse created = roomService.create(host.userId(), new CreateRoomRequest(type, "송년회", OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(kim.userId(), created.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		roomService.join(lee.userId(), created.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		return created;
	}

	private long addOption(CreateRoomResponse target, LocalDate date) {
		dateVoteService.addDateOption(host.userId(), target.roomId(), date);
		return jdbcTemplate.queryForObject(
			"SELECT id FROM date_options WHERE room_id = ? AND date = ? AND deleted_at IS NULL",
			Long.class, target.roomId(), date);
	}

	private ResultActions list(String token, CreateRoomResponse target) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/date-options", target.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions vote(String token, CreateRoomResponse target, long optionId, String answer)
		throws Exception {
		return mockMvc.perform(put("/api/rooms/{roomId}/date-options/{optionId}/votes/me", target.roomId(), optionId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"answer\":\"%s\"}".formatted(answer)));
	}

	private ResultActions cancel(String token, CreateRoomResponse target, long optionId) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/date-options/{optionId}/votes/me", target.roomId(),
			optionId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
