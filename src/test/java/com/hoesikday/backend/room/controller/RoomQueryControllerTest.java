package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.hoesikday.backend.user.entity.DietTag;
import com.hoesikday.backend.user.service.UserService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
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

/** 내 회식 목록·회식 상세 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomQueryControllerTest {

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
	private long sadang;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, subway_stations CASCADE");
		sadang = jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES ('사당', '2호선', 'SEOUL', ST_SetSRID(ST_MakePoint(126.98, 37.47), 4326)::geography)
			RETURNING id""", Long.class);
		host = userService.create(new CreateUserRequest("박대리", sadang, null, null, null, null, null, null, true), "JUnit");
		guest = userService.create(
			new CreateUserRequest("김팀장", sadang, null, null, null, null, List.of(DietTag.SEAFOOD), "오이", true), "JUnit");
	}

	@Test
	void 회식_상세의_멤버_목록에는_집과_회사가_없고_내_정보에만_내_집이_있다() throws Exception {
		CreateRoomResponse room = createRoom("12월 팀 송년회", RoomType.OFFICIAL);
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(PANGYO_OFFICE, TestAddresses.GANGNAM_KEY, false));

		getRoom(guest.token(), room.roomId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.roomId").value(room.roomId()))
			.andExpect(jsonPath("$.data.title").value("12월 팀 송년회"))
			.andExpect(jsonPath("$.data.type").value("OFFICIAL"))
			.andExpect(jsonPath("$.data.code").value(room.code()))
			.andExpect(jsonPath("$.data.host").value(false))
			.andExpect(jsonPath("$.data.progress").value("PLANNING"))
			.andExpect(jsonPath("$.data.progressLabel").value("진행 중"))
			.andExpect(jsonPath("$.data.startTime").value("19:00"))
			.andExpect(jsonPath("$.data.endTime").value("21:30"))
			.andExpect(jsonPath("$.data.durationLabel").value("2시간 반"))
			.andExpect(jsonPath("$.data.budgetPerPerson").value(50000))
			.andExpect(jsonPath("$.data.memberCount").value(2))
			// 멤버 목록: 방장 먼저, 집·회사 없음
			.andExpect(jsonPath("$.data.members[*].name", contains("박대리", "김팀장")))
			.andExpect(jsonPath("$.data.members[*].host", contains(true, false)))
			.andExpect(jsonPath("$.data.members[*].me", contains(false, true)))
			.andExpect(jsonPath("$.data.members[1].drinks").value(false))
			.andExpect(jsonPath("$.data.members[1].dietTags[*].label", contains("해산물")))
			.andExpect(jsonPath("$.data.members[1].dietNote").value("오이"))
			.andExpect(jsonPath("$.data.members[0].homeStation").doesNotExist())
			.andExpect(jsonPath("$.data.members[0].homeRoadAddress").doesNotExist())
			.andExpect(jsonPath("$.data.members[0].homeType").doesNotExist())
			.andExpect(jsonPath("$.data.members[0].officeRoadAddress").doesNotExist())
			// 내 정보: 내 집, 이 회식의 회사·술
			.andExpect(jsonPath("$.data.me.homeType").value("STA"))
			.andExpect(jsonPath("$.data.me.homeStation.name").value("사당"))
			.andExpect(jsonPath("$.data.me.officeRoadAddress").value(PANGYO_OFFICE))
			.andExpect(jsonPath("$.data.me.officeArea").value("성남시 분당구"))
			.andExpect(jsonPath("$.data.me.drinks").value(false))
			.andExpect(jsonPath("$.data.me.dietTags[*].code", contains("SEAFOOD")));

		// 방장이 같은 API를 부르면 me에는 방장 정보가 들어간다
		getRoom(host.token(), room.roomId())
			.andExpect(jsonPath("$.data.host").value(true))
			.andExpect(jsonPath("$.data.me.officeRoadAddress").value(GANGNAM_OFFICE))
			.andExpect(jsonPath("$.data.me.drinks").value(true))
			.andExpect(jsonPath("$.data.me.dietTags", empty()));
	}

	@Test
	void 참여자가_아니거나_나갔거나_삭제한_회식은_404다() throws Exception {
		CreateRoomResponse room = createRoom("송년회", RoomType.OFFICIAL);

		getRoom(guest.token(), room.roomId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		getRoom(guest.token(), 999_999L).andExpect(status().isNotFound());

		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));
		getRoom(guest.token(), room.roomId()).andExpect(status().isOk());
		jdbcTemplate.update("UPDATE room_members SET left_at = now() WHERE user_id = ?", guest.userId());
		getRoom(guest.token(), room.roomId()).andExpect(status().isNotFound());
		// 나간 사람은 멤버 수에서도 빠진다
		getRoom(host.token(), room.roomId()).andExpect(jsonPath("$.data.memberCount").value(1));

		jdbcTemplate.update("UPDATE rooms SET deleted_at = now()");
		getRoom(host.token(), room.roomId()).andExpect(status().isNotFound());
	}

	@Test
	void 토큰이_없으면_목록과_상세를_볼_수_없다() throws Exception {
		CreateRoomResponse room = createRoom("송년회", RoomType.OFFICIAL);

		mockMvc.perform(get("/api/rooms")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/rooms/{roomId}", room.roomId())).andExpect(status().isUnauthorized());
	}

	@Test
	void 목록은_진행_중_확정_완료_순이고_상태는_확정_날짜로_정한다() throws Exception {
		LocalDate today = LocalDate.now(TimeConfig.KOREA);
		CreateRoomResponse planningOld = createRoom("진행 중 1", RoomType.OFFICIAL);
		CreateRoomResponse doneLongAgo = createRoom("완료 - 오래전", RoomType.FLASH);
		CreateRoomResponse confirmedNextWeek = createRoom("확정 - 다음 주", RoomType.OFFICIAL);
		CreateRoomResponse confirmedToday = createRoom("확정 - 오늘", RoomType.FLASH);
		CreateRoomResponse doneYesterday = createRoom("완료 - 어제", RoomType.FLASH);
		CreateRoomResponse planningNew = createRoom("진행 중 2", RoomType.OFFICIAL);
		confirm(doneLongAgo, today.minusDays(30));
		confirm(confirmedNextWeek, today.plusDays(7));
		confirm(confirmedToday, today);
		confirm(doneYesterday, today.minusDays(1));

		getMyRooms(host.token(), "ALL")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].title", contains(
				"진행 중 2", "진행 중 1", "확정 - 오늘", "확정 - 다음 주", "완료 - 어제", "완료 - 오래전")))
			.andExpect(jsonPath("$.data[*].progress", contains(
				"PLANNING", "PLANNING", "CONFIRMED", "CONFIRMED", "DONE", "DONE")))
			.andExpect(jsonPath("$.data[2].confirmedDate").value(today.toString()))
			.andExpect(jsonPath("$.data[2].progressLabel").value("확정"))
			.andExpect(jsonPath("$.data[0].confirmedDate").doesNotExist())
			.andExpect(jsonPath("$.data[0].roomId").value(planningNew.roomId()))
			.andExpect(jsonPath("$.data[0].host").value(true))
			.andExpect(jsonPath("$.data[0].startTime").value("19:00"))
			.andExpect(jsonPath("$.data[0].officeArea").value("서울 강남구"));
		assertThat(planningOld.roomId()).isNotNull();
	}

	@Test
	void 내가_만든_초대받은으로_나눠_보고_지역은_내_회사_기준이다() throws Exception {
		CreateRoomResponse hostedByMe = createRoom("박대리가 만든 회식", RoomType.OFFICIAL);
		CreateRoomResponse hostedByGuest = roomService.create(guest.userId(), new CreateRoomRequest(RoomType.FLASH, "김팀장이 만든 번개", PANGYO_OFFICE, TestAddresses.GANGNAM_KEY, LocalTime.of(20, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(host.userId(), hostedByGuest.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));

		getMyRooms(host.token(), "HOSTED")
			.andExpect(jsonPath("$.data[*].roomId", contains(hostedByMe.roomId().intValue())));
		getMyRooms(host.token(), "INVITED")
			.andExpect(jsonPath("$.data[*].roomId", contains(hostedByGuest.roomId().intValue())))
			.andExpect(jsonPath("$.data[0].host").value(false))
			// 방장(김팀장) 회사는 판교지만, 박대리는 강남으로 참여했으므로 박대리 목록에는 강남
			.andExpect(jsonPath("$.data[0].officeArea").value("서울 강남구"));
		getMyRooms(host.token(), "ALL").andExpect(jsonPath("$.data.length()").value(2));
		// filter를 빼면 전체
		mockMvc.perform(get("/api/rooms").header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(jsonPath("$.data.length()").value(2));
	}

	@Test
	void 나간_회식과_삭제한_회식은_목록에_없다() throws Exception {
		CreateRoomResponse left = roomService.create(guest.userId(), new CreateRoomRequest(RoomType.FLASH, "나간 번개", PANGYO_OFFICE, TestAddresses.GANGNAM_KEY, LocalTime.of(20, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(host.userId(), left.code(), new JoinRoomRequest(GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY, null));
		jdbcTemplate.update("UPDATE room_members SET left_at = now() WHERE room_id = ? AND user_id = ?",
			left.roomId(), host.userId());
		CreateRoomResponse deleted = createRoom("삭제한 회식", RoomType.OFFICIAL);
		jdbcTemplate.update("UPDATE rooms SET deleted_at = now() WHERE id = ?", deleted.roomId());
		createRoom("남은 회식", RoomType.OFFICIAL);

		getMyRooms(host.token(), "ALL").andExpect(jsonPath("$.data[*].title", contains("남은 회식")));
	}

	@Test
	void 모르는_탭이면_400이다() throws Exception {
		getMyRooms(host.token(), "MINE").andExpect(status().isBadRequest());
	}

	private CreateRoomResponse createRoom(String title, RoomType type) {
		return roomService.create(host.userId(), new CreateRoomRequest(type, title, GANGNAM_OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HALF_HOURS, 50000, null));
	}

	private void confirm(CreateRoomResponse room, LocalDate date) {
		Long dateOptionId = jdbcTemplate.queryForObject("""
			INSERT INTO date_options (room_id, added_by, date, created_at)
			VALUES (?, (SELECT id FROM room_members WHERE room_id = ? AND role = 'HOST'), ?, now())
			RETURNING id""", Long.class, room.roomId(), room.roomId(), date);
		jdbcTemplate.update("UPDATE rooms SET confirmed_date_option_id = ? WHERE id = ?", dateOptionId, room.roomId());
	}

	private ResultActions getMyRooms(String token, String filter) throws Exception {
		return mockMvc.perform(get("/api/rooms").param("filter", filter)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions getRoom(String token, Long roomId) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
