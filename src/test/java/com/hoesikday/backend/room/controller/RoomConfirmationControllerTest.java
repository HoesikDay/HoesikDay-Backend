package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import java.time.LocalDate;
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

/** 회식 확정·확정 취소 API와 확정 중 투표 잠금을 실제 PostgreSQL 컨테이너로 확인 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomConfirmationControllerTest {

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
	private long station;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		host = createUser("박대리");
		guest = createUser("김팀장");
		outsider = createUser("이과장");
		station = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
	}

	@Test
	void 방장이_날짜와_장소를_확정하면_회식_상세와_목록에_나온다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long date = addDate(room, TODAY.plusDays(7));
		long venue = addVenue(room, "을지로 노가리");

		confirm(host.token(), room, date, venue)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.progress").value("CONFIRMED"))
			.andExpect(jsonPath("$.data.confirmedDate").value(TODAY.plusDays(7).toString()))
			.andExpect(jsonPath("$.data.confirmedPlaceName").value("을지로 노가리"))
			.andExpect(jsonPath("$.data.confirmedDateOptionId").value(date))
			.andExpect(jsonPath("$.data.confirmedVenueCandidateId").value(venue))
			.andExpect(jsonPath("$.data.confirmedAt").isNotEmpty());

		Map<String, Object> row = jdbcTemplate.queryForMap(
			"SELECT confirmed_date_option_id, confirmed_venue_id, confirmed_at FROM rooms WHERE id = ?", room.roomId());
		assertThat(row.get("confirmed_date_option_id")).isEqualTo(date);
		assertThat(row.get("confirmed_venue_id")).isEqualTo(venue);
		assertThat(row.get("confirmed_at")).isNotNull();

		// 다른 멤버의 홈 목록에도 확정으로 표시
		mockMvc.perform(get("/api/rooms").header(HttpHeaders.AUTHORIZATION, "Bearer " + guest.token()))
			.andExpect(jsonPath("$.data[0].progress").value("CONFIRMED"))
			.andExpect(jsonPath("$.data[0].confirmedPlaceName").value("을지로 노가리"));
	}

	@Test
	void 확정된_회식을_다시_확정하면_새_날짜와_장소로_바뀐다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long first = addDate(room, TODAY.plusDays(7));
		long second = addDate(room, TODAY.plusDays(9));
		long grill = addVenue(room, "역삼 숯불갈비");
		long pub = addVenue(room, "을지로 노가리");
		confirm(host.token(), room, first, grill).andExpect(status().isOk());

		confirm(host.token(), room, second, pub)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.confirmedDate").value(TODAY.plusDays(9).toString()))
			.andExpect(jsonPath("$.data.confirmedPlaceName").value("을지로 노가리"));
	}

	@Test
	void 오늘_날짜는_확정할_수_있고_지난_날짜는_400이다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long today = addDate(room, TODAY);
		long past = addDate(room, TODAY.plusDays(1));
		long venue = addVenue(room, "을지로 노가리");
		// 후보로 올릴 때는 미래였지만 시간이 지나 지난 날짜가 된 후보
		jdbcTemplate.update("UPDATE date_options SET date = ? WHERE id = ?", TODAY.minusDays(1), past);

		confirm(host.token(), room, past, venue)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ROOM_400_2"));
		confirm(host.token(), room, today, venue)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.progress").value("CONFIRMED"));
	}

	@Test
	void 방장이_아니면_번개에서도_확정과_취소를_할_수_없다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long date = addDate(room, TODAY.plusDays(3));
		long venue = addVenue(room, "을지로 노가리");

		confirm(guest.token(), room, date, venue)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		confirm(host.token(), room, date, venue).andExpect(status().isOk());
		cancel(guest.token(), room)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		// 참여하지 않은 사람에게는 회식이 있는지도 비공개
		confirm(outsider.token(), room, date, venue)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
	}

	@Test
	void 다른_회식이나_삭제한_후보는_404이고_하나만_보내면_400이다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		CreateRoomResponse other = createRoom(RoomType.OFFICIAL);
		long date = addDate(room, TODAY.plusDays(7));
		long venue = addVenue(room, "을지로 노가리");
		long otherDate = addDate(other, TODAY.plusDays(7));
		long otherVenue = addVenue(other, "을지로 노가리");
		long deletedVenue = addVenue(room, "역삼 숯불갈비");
		mockMvc.perform(delete("/api/rooms/{roomId}/venue-candidates/{id}", room.roomId(), deletedVenue)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(status().isOk());

		confirm(host.token(), room, otherDate, venue)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("VOTE_404_1"));
		confirm(host.token(), room, date, otherVenue)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("VOTE_404_2"));
		confirm(host.token(), room, date, deletedVenue)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("VOTE_404_2"));
		mockMvc.perform(put("/api/rooms/{roomId}/confirmation", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"dateOptionId\":%d}".formatted(date)))
			.andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForObject("SELECT confirmed_date_option_id FROM rooms WHERE id = ?",
			Long.class, room.roomId())).isNull();
	}

	@Test
	void 확정된_동안은_후보_추가_삭제와_투표가_잠긴다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long date = addDate(room, TODAY.plusDays(7));
		long otherDate = addDate(room, TODAY.plusDays(8));
		long venue = addVenue(room, "을지로 노가리");
		long otherVenue = addVenue(room, "역삼 숯불갈비");
		confirm(host.token(), room, date, venue).andExpect(status().isOk());

		String datePath = "/api/rooms/{roomId}/date-options";
		String venuePath = "/api/rooms/{roomId}/venue-candidates";
		expectLocked(mockMvc.perform(post(datePath, room.roomId()).header(HttpHeaders.AUTHORIZATION, bearer(guest))
			.contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"%s\"}".formatted(TODAY.plusDays(10)))));
		expectLocked(mockMvc.perform(delete(datePath + "/{id}", room.roomId(), otherDate)
			.header(HttpHeaders.AUTHORIZATION, bearer(host))));
		expectLocked(mockMvc.perform(put(datePath + "/{id}/votes/me", room.roomId(), date)
			.header(HttpHeaders.AUTHORIZATION, bearer(guest))
			.contentType(MediaType.APPLICATION_JSON).content("{\"answer\":\"YES\"}")));
		expectLocked(mockMvc.perform(delete(datePath + "/{id}/votes/me", room.roomId(), date)
			.header(HttpHeaders.AUTHORIZATION, bearer(guest))));
		expectLocked(mockMvc.perform(post(venuePath, room.roomId()).header(HttpHeaders.AUTHORIZATION, bearer(guest))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"강남 막창\",\"stationId\":%d,\"category\":\"MEAT\"}".formatted(station))));
		expectLocked(mockMvc.perform(delete(venuePath + "/{id}", room.roomId(), otherVenue)
			.header(HttpHeaders.AUTHORIZATION, bearer(host))));
		expectLocked(mockMvc.perform(put(venuePath + "/{id}/votes/me", room.roomId(), venue)
			.header(HttpHeaders.AUTHORIZATION, bearer(guest))));
		expectLocked(mockMvc.perform(delete(venuePath + "/{id}/votes/me", room.roomId(), venue)
			.header(HttpHeaders.AUTHORIZATION, bearer(guest))));

		// 목록 조회는 가능, 화면이 버튼을 숨기도록 잠김 여부 응답
		mockMvc.perform(get(datePath, room.roomId()).header(HttpHeaders.AUTHORIZATION, bearer(host)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.roomConfirmed").value(true))
			.andExpect(jsonPath("$.data.canManageOptions").value(false))
			.andExpect(jsonPath("$.data.canVote").value(false))
			.andExpect(jsonPath("$.data.options.length()").value(2));
		mockMvc.perform(get(venuePath, room.roomId()).header(HttpHeaders.AUTHORIZATION, bearer(host)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.roomConfirmed").value(true))
			.andExpect(jsonPath("$.data.canAdd").value(false))
			.andExpect(jsonPath("$.data.canVote").value(false))
			.andExpect(jsonPath("$.data.candidates[0].canDelete").value(false))
			.andExpect(jsonPath("$.data.candidates[1].canDelete").value(false))
			.andExpect(jsonPath("$.data.candidates.length()").value(2));
	}

	@Test
	void 확정을_취소하면_투표가_다시_열리고_그동안의_투표는_남는다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long date = addDate(room, TODAY.plusDays(7));
		long venue = addVenue(room, "을지로 노가리");
		mockMvc.perform(put("/api/rooms/{roomId}/venue-candidates/{id}/votes/me", room.roomId(), venue)
				.header(HttpHeaders.AUTHORIZATION, bearer(guest)))
			.andExpect(status().isOk());
		confirm(host.token(), room, date, venue).andExpect(status().isOk());

		cancel(host.token(), room)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.progress").value("PLANNING"))
			.andExpect(jsonPath("$.data.confirmedDate").doesNotExist())
			.andExpect(jsonPath("$.data.confirmedPlaceName").doesNotExist())
			.andExpect(jsonPath("$.data.confirmedAt").doesNotExist());
		assertThat(jdbcTemplate.queryForMap(
			"SELECT confirmed_date_option_id, confirmed_venue_id, confirmed_at FROM rooms WHERE id = ?", room.roomId()))
			.containsEntry("confirmed_date_option_id", null)
			.containsEntry("confirmed_venue_id", null)
			.containsEntry("confirmed_at", null);

		mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, bearer(guest)))
			.andExpect(jsonPath("$.data.roomConfirmed").value(false))
			.andExpect(jsonPath("$.data.canVote").value(true))
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(1));
		mockMvc.perform(put("/api/rooms/{roomId}/date-options/{id}/votes/me", room.roomId(), date)
				.header(HttpHeaders.AUTHORIZATION, bearer(guest))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"answer\":\"YES\"}"))
			.andExpect(status().isOk());
		// 확정 전에 취소해도 성공
		cancel(host.token(), room).andExpect(status().isOk());
	}

	@Test
	void 지난_회식은_확정을_취소하거나_바꿀_수_없다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long date = addDate(room, TODAY);
		long otherDate = addDate(room, TODAY.plusDays(7));
		long venue = addVenue(room, "을지로 노가리");
		confirm(host.token(), room, date, venue).andExpect(status().isOk());
		// 확정한 뒤 하루가 지난 회식
		jdbcTemplate.update("UPDATE date_options SET date = ? WHERE id = ?", TODAY.minusDays(1), date);
		int notifications = countNotifications(room);

		cancel(host.token(), room)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ROOM_409_1"));
		confirm(host.token(), room, otherDate, venue)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ROOM_409_1"));

		assertThat(jdbcTemplate.queryForMap(
			"SELECT confirmed_date_option_id, confirmed_venue_id FROM rooms WHERE id = ?", room.roomId()))
			.containsEntry("confirmed_date_option_id", date)
			.containsEntry("confirmed_venue_id", venue);
		assertThat(countNotifications(room)).isEqualTo(notifications);
	}

	@Test
	void 회식_당일에는_확정을_바꾸거나_취소할_수_있다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long today = addDate(room, TODAY);
		long otherDate = addDate(room, TODAY.plusDays(7));
		long venue = addVenue(room, "을지로 노가리");
		confirm(host.token(), room, today, venue).andExpect(status().isOk());

		confirm(host.token(), room, otherDate, venue).andExpect(status().isOk());
		confirm(host.token(), room, today, venue).andExpect(status().isOk());
		cancel(host.token(), room)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.progress").value("PLANNING"));
	}

	private int countNotifications(CreateRoomResponse room) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM notification_outbox WHERE room_id = ?",
			Integer.class, room.roomId());
	}

	private void expectLocked(ResultActions result) throws Exception {
		result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VOTE_409_6"));
	}

	private CreateUserResponse createUser(String name) {
		return userService.create(new CreateUserRequest(name, null, null, null, null, null, null, null, null), "JUnit");
	}

	private CreateRoomResponse createRoom(RoomType type) {
		CreateRoomResponse room = roomService.create(host.userId(), new CreateRoomRequest(type, "송년회", OFFICE,
			TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(guest.userId(), room.code(), new JoinRoomRequest(OFFICE, TestAddresses.GANGNAM_KEY, null));
		return room;
	}

	private long addDate(CreateRoomResponse room, LocalDate date) throws Exception {
		mockMvc.perform(post("/api/rooms/{roomId}/date-options", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, bearer(host))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"date\":\"%s\"}".formatted(date)))
			.andExpect(status().isCreated());
		return jdbcTemplate.queryForObject(
			"SELECT id FROM date_options WHERE room_id = ? AND date = ? AND deleted_at IS NULL",
			Long.class, room.roomId(), date);
	}

	/** 직접 입력한 장소 후보 추가 */
	private long addVenue(CreateRoomResponse room, String name) throws Exception {
		mockMvc.perform(post("/api/rooms/{roomId}/venue-candidates", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, bearer(host))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"%s\",\"stationId\":%d,\"category\":\"PUB\"}".formatted(name, station)))
			.andExpect(status().isCreated());
		return jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates WHERE room_id = ?",
			Long.class, room.roomId());
	}

	private ResultActions confirm(String token, CreateRoomResponse room, long dateOptionId, long venueCandidateId)
		throws Exception {
		return mockMvc.perform(put("/api/rooms/{roomId}/confirmation", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"dateOptionId\":%d,\"venueCandidateId\":%d}".formatted(dateOptionId, venueCandidateId)));
	}

	private ResultActions cancel(String token, CreateRoomResponse room) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/confirmation", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private static String bearer(CreateUserResponse user) {
		return "Bearer " + user.token();
	}
}
