package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 초대 미리보기·참여 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InviteControllerTest {

	private static final LocalDate TODAY = LocalDate.now(TimeConfig.KOREA);
	private static final String HOST_OFFICE = "서울특별시 강남구 테헤란로 28";
	private static final String JOIN_SAME_OFFICE = """
		{"officeRoadAddress":"서울특별시 강남구 테헤란로 28","officeAddressKey":"1168010100-116803122010-0-152-0"}""";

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
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		guest = userService.create(new CreateUserRequest("김팀장", null, null, null, null, null, null, null, null), "JUnit");
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.FLASH, "오늘 성수 번개", HOST_OFFICE, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 30), RoomDuration.THREE_HOURS, null, null));
	}

	@Test
	void 토큰_없이_미리보기를_볼_수_있고_멤버_목록은_없다() throws Exception {
		mockMvc.perform(get("/api/rooms/invite/{code}", room.code()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("오늘 성수 번개"))
			.andExpect(jsonPath("$.data.type").value("FLASH"))
			.andExpect(jsonPath("$.data.hostName").value("박대리"))
			.andExpect(jsonPath("$.data.hostOfficeRoadAddress").value(HOST_OFFICE))
			.andExpect(jsonPath("$.data.hostOfficeArea").value("서울 강남구"))
			.andExpect(jsonPath("$.data.startTime").value("19:30"))
			.andExpect(jsonPath("$.data.endTime").value("22:30"))
			.andExpect(jsonPath("$.data.duration").value("THREE_HOURS"))
			.andExpect(jsonPath("$.data.durationLabel").value("3시간"))
			.andExpect(jsonPath("$.data.memberCount").value(1))
			.andExpect(jsonPath("$.data.confirmedDate").doesNotExist())
			.andExpect(jsonPath("$.data.confirmedPlaceName").doesNotExist())
			.andExpect(jsonPath("$.data.alreadyJoined").doesNotExist())
			.andExpect(jsonPath("$.data.roomId").doesNotExist())
			.andExpect(jsonPath("$.data.members").doesNotExist());
	}

	@Test
	void 토큰을_보내면_이미_참여했는지_알려주고_참여자에게만_회식_ID를_준다() throws Exception {
		preview(guest.token())
			.andExpect(jsonPath("$.data.alreadyJoined").value(false))
			.andExpect(jsonPath("$.data.roomId").doesNotExist());

		preview(host.token())
			.andExpect(jsonPath("$.data.alreadyJoined").value(true))
			.andExpect(jsonPath("$.data.roomId").value(room.roomId()));
	}

	@Test
	void 틀린_토큰으로도_미리보기는_볼_수_있다() throws Exception {
		preview("wrong-token")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.alreadyJoined").doesNotExist());
	}

	@Test
	void 확정된_날짜를_보여준다() throws Exception {
		Long dateOptionId = jdbcTemplate.queryForObject("""
			INSERT INTO date_options (room_id, added_by, date, created_at)
			VALUES (?, (SELECT id FROM room_members WHERE room_id = ?), DATE '2026-11-26', now())
			RETURNING id""", Long.class, room.roomId(), room.roomId());
		jdbcTemplate.update("UPDATE rooms SET confirmed_date_option_id = ? WHERE id = ?", dateOptionId, room.roomId());

		preview(null).andExpect(jsonPath("$.data.confirmedDate").value("2026-11-26"));
	}

	@Test
	void 확정_전이면_후보가_없을_때_빈_목록을_준다() throws Exception {
		preview(null)
			.andExpect(jsonPath("$.data.dateOptions").isArray())
			.andExpect(jsonPath("$.data.dateOptions").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates").isArray())
			.andExpect(jsonPath("$.data.venueCandidates").isEmpty());
	}

	@Test
	void 확정_전이면_토큰_없이도_날짜는_날짜순_장소는_올린_순서로_보여주고_사람_정보는_없다() throws Exception {
		long yeoksam = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		long grill = PlaceFixtures.restaurant(jdbcTemplate, "역삼 숯불갈비", "MEAT", "서울특별시 강남구 테헤란로 150",
			37.5003, 127.0368);
		// 2km 안에 역이 없는 가게 (제주)
		long farAway = PlaceFixtures.restaurant(jdbcTemplate, "제주 흑돼지", "MEAT", null, 33.4996, 126.5312);
		join(guest.token(), room.code(), JOIN_SAME_OFFICE).andExpect(status().isCreated());

		addDateOption(host.token(), TODAY.plusDays(10));
		addDateOption(guest.token(), TODAY.plusDays(3));
		long deletedOption = addDateOption(host.token(), TODAY.plusDays(5));
		addVenue(host.token(), "{\"restaurantId\":%d}".formatted(grill));
		addVenue(guest.token(), """
			{"name":"을지로 노가리","stationId":%d,"category":"PUB","pricePerPerson":28000}""".formatted(yeoksam));
		addVenue(host.token(), "{\"restaurantId\":%d}".formatted(farAway));
		jdbcTemplate.update("UPDATE date_options SET deleted_at = now() WHERE id = ?", deletedOption);
		// 모두 투표해 둔다: 누가 어디에 투표했는지·표 수는 미리보기에 나오면 안 된다
		jdbcTemplate.update("""
			INSERT INTO venue_votes (venue_candidate_id, room_member_id, created_at)
			SELECT c.id, m.id, now() FROM venue_candidates c JOIN room_members m ON m.room_id = c.room_id""");

		preview(null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.dateOptions",
				contains(TODAY.plusDays(3).toString(), TODAY.plusDays(10).toString())))
			.andExpect(jsonPath("$.data.venueCandidates.length()").value(3))
			.andExpect(jsonPath("$.data.venueCandidates[0].name").value("역삼 숯불갈비"))
			.andExpect(jsonPath("$.data.venueCandidates[0].category").value("MEAT"))
			.andExpect(jsonPath("$.data.venueCandidates[0].station.stationId").value(yeoksam))
			.andExpect(jsonPath("$.data.venueCandidates[0].station.name").value("역삼"))
			// 직접 입력한 후보도 종류·역이 있다
			.andExpect(jsonPath("$.data.venueCandidates[1].name").value("을지로 노가리"))
			.andExpect(jsonPath("$.data.venueCandidates[1].category").value("PUB"))
			.andExpect(jsonPath("$.data.venueCandidates[1].station.stationId").value(yeoksam))
			.andExpect(jsonPath("$.data.venueCandidates[2].name").value("제주 흑돼지"))
			.andExpect(jsonPath("$.data.venueCandidates[2].station").doesNotExist())
			// 사람 정보·표 수·금액·주소는 넣지 않는다
			.andExpect(jsonPath("$.data.venueCandidates[*].voteCount").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates[*].voters").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates[*].addedBy").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates[*].pricePerPerson").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates[*].roadAddress").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates[*].candidateId").isEmpty())
			.andExpect(jsonPath("$.data.members").doesNotExist());
	}

	@Test
	void 확정된_회식이면_후보는_빈_목록이다() throws Exception {
		long optionId = addDateOption(host.token(), TODAY.plusDays(3));
		addDateOption(host.token(), TODAY.plusDays(4));
		jdbcTemplate.update("UPDATE rooms SET confirmed_date_option_id = ? WHERE id = ?", optionId, room.roomId());

		preview(null)
			.andExpect(jsonPath("$.data.confirmedDate").value(TODAY.plusDays(3).toString()))
			.andExpect(jsonPath("$.data.dateOptions").isEmpty())
			.andExpect(jsonPath("$.data.venueCandidates").isEmpty());
	}

	@Test
	void 없는_코드나_삭제한_회식이면_404다() throws Exception {
		mockMvc.perform(get("/api/rooms/invite/ZZZZZZZZ"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));

		jdbcTemplate.update("UPDATE rooms SET deleted_at = now()");
		preview(null).andExpect(status().isNotFound());
		join(guest.token(), room.code(), JOIN_SAME_OFFICE).andExpect(status().isNotFound());
	}

	@Test
	void 참여하면_일반_참여자로_저장하고_회식_ID를_돌려준다() throws Exception {
		join(guest.token(), room.code(), JOIN_SAME_OFFICE)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.roomId").value(room.roomId()));

		Map<String, Object> member = memberOf(guest.userId());
		assertThat(member)
			.containsEntry("role", "MEMBER")
			.containsEntry("required", false)
			.containsEntry("office_road_address", HOST_OFFICE)
			// 술 여부를 보내지 않으면 내 정보의 음주 여부(기본 true)
			.containsEntry("drinks", true)
			.containsEntry("left_at", null);
		preview(null).andExpect(jsonPath("$.data.memberCount").value(2));
		preview(guest.token())
			.andExpect(jsonPath("$.data.alreadyJoined").value(true))
			.andExpect(jsonPath("$.data.roomId").value(room.roomId()));
	}

	@Test
	void 내_정보_회사가_비어_있을_때만_참여한_회사로_채운다() throws Exception {
		join(guest.token(), room.code(), """
			{"officeRoadAddress":" 경기도 성남시 분당구 정자일로 74 ","officeAddressKey":"1168010100-116803122010-0-152-0"}""").andExpect(status().isCreated());
		assertThat(userOffice(guest.userId())).isEqualTo("경기도 성남시 분당구 정자일로 74");
		assertThat(memberOf(guest.userId())).containsEntry("office_road_address", "경기도 성남시 분당구 정자일로 74");

		// 다른 회식에 다른 회사로 참여해도 내 정보 회사는 그대로다
		CreateRoomResponse other = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회", HOST_OFFICE, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		join(guest.token(), other.code(), JOIN_SAME_OFFICE).andExpect(status().isCreated());
		assertThat(userOffice(guest.userId())).isEqualTo("경기도 성남시 분당구 정자일로 74");
	}

	@Test
	void 술_여부는_이_회식에만_저장하고_내_정보는_바꾸지_않는다() throws Exception {
		join(guest.token(), room.code(), """
			{"officeRoadAddress":"서울특별시 강남구 테헤란로 28","officeAddressKey":"1168010100-116803122010-0-152-0","drinks":false}""").andExpect(status().isCreated());

		assertThat(memberOf(guest.userId())).containsEntry("drinks", false);
		assertThat(jdbcTemplate.queryForObject("SELECT drinks FROM users WHERE id = ?", Boolean.class,
			guest.userId())).isTrue();
	}

	@Test
	void 이미_참여_중이면_409다() throws Exception {
		join(guest.token(), room.code(), JOIN_SAME_OFFICE).andExpect(status().isCreated());

		join(guest.token(), room.code(), JOIN_SAME_OFFICE)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ROOM_409"));
		// 방장도 이미 참여 중이다
		join(host.token(), room.code(), JOIN_SAME_OFFICE).andExpect(status().isConflict());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_members", Long.class)).isEqualTo(2);
	}

	@Test
	void 나갔던_회식에_다시_참여하면_예전_기록을_되살리고_이번_값으로_바꾼다() throws Exception {
		join(guest.token(), room.code(), JOIN_SAME_OFFICE).andExpect(status().isCreated());
		jdbcTemplate.update("UPDATE room_members SET left_at = now() WHERE user_id = ?", guest.userId());
		preview(null).andExpect(jsonPath("$.data.memberCount").value(1));
		preview(guest.token()).andExpect(jsonPath("$.data.alreadyJoined").value(false));

		join(guest.token(), room.code(), """
			{"officeRoadAddress":"경기도 성남시 분당구 정자일로 74","officeAddressKey":"1168010100-116803122010-0-152-0","drinks":false}""").andExpect(status().isCreated());

		assertThat(memberOf(guest.userId()))
			.containsEntry("left_at", null)
			.containsEntry("office_road_address", "경기도 성남시 분당구 정자일로 74")
			.containsEntry("drinks", false);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_members WHERE user_id = ?", Long.class,
			guest.userId())).isEqualTo(1);
	}

	@Test
	void 토큰이_없으면_참여할_수_없다() throws Exception {
		mockMvc.perform(post("/api/rooms/invite/{code}/members", room.code())
				.contentType(MediaType.APPLICATION_JSON)
				.content(JOIN_SAME_OFFICE))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void 회사가_비어_있거나_길면_400이고_참여하지_않는다() throws Exception {
		join(guest.token(), room.code(), """
			{"officeRoadAddress":"   ","officeAddressKey":"1168010100-116803122010-0-152-0"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회사 주소를 입력하세요."));
		join(guest.token(), room.code(), """
			{"officeRoadAddress":"%s","officeAddressKey":"1168010100-116803122010-0-152-0"}""".formatted("가".repeat(201)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("회사 주소는 200자 이하여야 합니다."));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_members WHERE user_id = ?", Long.class,
			guest.userId())).isZero();
	}

	private Map<String, Object> memberOf(Long userId) {
		return jdbcTemplate.queryForMap("SELECT * FROM room_members WHERE room_id = ? AND user_id = ?",
			room.roomId(), userId);
	}

	private String userOffice(Long userId) {
		return jdbcTemplate.queryForObject("SELECT office_road_address FROM users WHERE id = ?", String.class, userId);
	}

	private ResultActions preview(String token) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/rooms/invite/{code}", room.code());
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	private long addDateOption(String token, LocalDate date) throws Exception {
		mockMvc.perform(post("/api/rooms/{roomId}/date-options", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"date\":\"%s\"}".formatted(date)))
			.andExpect(status().isCreated());
		return jdbcTemplate.queryForObject("SELECT id FROM date_options WHERE room_id = ? AND date = ? AND deleted_at IS NULL",
			Long.class, room.roomId(), date);
	}

	private void addVenue(String token, String json) throws Exception {
		mockMvc.perform(post("/api/rooms/{roomId}/venue-candidates", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(json))
			.andExpect(status().isCreated());
	}

	private ResultActions join(String token, String code, String json) throws Exception {
		return mockMvc.perform(post("/api/rooms/invite/{code}/members", code)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}
}
