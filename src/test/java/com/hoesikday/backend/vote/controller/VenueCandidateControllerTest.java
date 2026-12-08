package com.hoesikday.backend.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import java.time.LocalTime;
import java.util.List;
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

/** 장소 후보 추가·삭제와 장소 투표 API를 실제 PostgreSQL 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class VenueCandidateControllerTest {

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
	private CreateUserResponse lee;
	private long yeoksamStation;
	private long gangnamStation;
	private long gangnamSinbundang;
	private long yeoksamGrill;
	private long gangnamGrill;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		host = createUser("박대리");
		guest = createUser("김팀장");
		lee = createUser("이과장");

		yeoksamStation = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		gangnamStation = PlaceFixtures.station(jdbcTemplate, "강남", "2호선", 37.4979, 127.0276);
		gangnamSinbundang = PlaceFixtures.station(jdbcTemplate, "강남", "신분당선", 37.4966, 127.0283);
		yeoksamGrill = PlaceFixtures.restaurant(jdbcTemplate, "역삼 숯불갈비", "MEAT", "서울특별시 강남구 테헤란로 150",
			37.5003, 127.0368);
		gangnamGrill = PlaceFixtures.restaurant(jdbcTemplate, "강남 막창", "MEAT", null, 37.4978, 127.0277);
	}

	@Test
	void 검색한_가게를_올리면_이름_종류_주소와_가까운_역을_함께_보여준다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);

		add(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.canAdd").value(true))
			.andExpect(jsonPath("$.data.canVote").value(true))
			.andExpect(jsonPath("$.data.voterCount").value(3))
			.andExpect(jsonPath("$.data.candidates.length()").value(1))
			.andExpect(jsonPath("$.data.candidates[0].restaurantId").value(yeoksamGrill))
			.andExpect(jsonPath("$.data.candidates[0].name").value("역삼 숯불갈비"))
			.andExpect(jsonPath("$.data.candidates[0].category").value("MEAT"))
			.andExpect(jsonPath("$.data.candidates[0].roadAddress").value("서울특별시 강남구 테헤란로 150"))
			.andExpect(jsonPath("$.data.candidates[0].station.stationId").value(yeoksamStation))
			.andExpect(jsonPath("$.data.candidates[0].station.name").value("역삼"))
			.andExpect(jsonPath("$.data.candidates[0].pricePerPerson").doesNotExist())
			.andExpect(jsonPath("$.data.candidates[0].addedBy.name").value("박대리"))
			.andExpect(jsonPath("$.data.candidates[0].addedBy.me").value(true))
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(0))
			.andExpect(jsonPath("$.data.candidates[0].votedByMe").value(false))
			.andExpect(jsonPath("$.data.candidates[0].canDelete").value(true))
			.andExpect(jsonPath("$.data.candidates[0].confirmed").value(false));
	}

	@Test
	void 직접_입력한_가게는_고른_역의_대표_역과_금액_지도_링크를_저장한다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);

		add(guest.token(), room.roomId(), """
			{"name":"  을지로 노가리 ","stationId":%d,"category":"PUB","pricePerPerson":28000,
			 "mapUrl":" https://place.map.kakao.com/12345 "}""".formatted(gangnamSinbundang))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.candidates[0].restaurantId").doesNotExist())
			.andExpect(jsonPath("$.data.candidates[0].name").value("을지로 노가리"))
			.andExpect(jsonPath("$.data.candidates[0].category").value("PUB"))
			.andExpect(jsonPath("$.data.candidates[0].roadAddress").doesNotExist())
			// 신분당선 강남을 골라도 역 검색의 stationId(대표 역)로 저장한다
			.andExpect(jsonPath("$.data.candidates[0].station.stationId").value(gangnamStation))
			.andExpect(jsonPath("$.data.candidates[0].pricePerPerson").value(28000))
			.andExpect(jsonPath("$.data.candidates[0].mapUrl").value("https://place.map.kakao.com/12345"))
			.andExpect(jsonPath("$.data.candidates[0].addedBy.name").value("김팀장"));
	}

	@Test
	void 검색한_가게에도_1인_금액과_지도_링크를_붙일_수_있다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);

		add(host.token(), room.roomId(), """
			{"restaurantId":%d,"pricePerPerson":45000,"mapUrl":""}""".formatted(yeoksamGrill))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.candidates[0].pricePerPerson").value(45000))
			.andExpect(jsonPath("$.data.candidates[0].mapUrl").doesNotExist());
	}

	@Test
	void 검색한_가게와_직접_입력을_섞거나_직접_입력_항목이_빠지면_400이다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);

		add(host.token(), room.roomId(), """
			{"restaurantId":%d,"name":"섞음"}""".formatted(yeoksamGrill))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VOTE_400_2"));
		add(host.token(), room.roomId(), """
			{"name":"을지로 노가리","stationId":%d}""".formatted(yeoksamStation))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VOTE_400_2"));
		add(host.token(), room.roomId(), """
			{"name":"   ","stationId":%d,"category":"PUB"}""".formatted(yeoksamStation))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VOTE_400_2"));
		add(host.token(), room.roomId(), "{}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VOTE_400_2"));
		assertThat(candidateCount()).isZero();
	}

	@Test
	void 값의_형식이_틀리면_400이다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		String manual = """
			{"name":"%s","stationId":%d,"category":"PUB","pricePerPerson":%d,"mapUrl":"%s"}""";

		add(host.token(), room.roomId(), manual.formatted("가".repeat(51), yeoksamStation, 10000, ""))
			.andExpect(status().isBadRequest());
		add(host.token(), room.roomId(), manual.formatted("노가리", yeoksamStation, 0, ""))
			.andExpect(status().isBadRequest());
		add(host.token(), room.roomId(), manual.formatted("노가리", yeoksamStation, 10000, "javascript:alert(1)"))
			.andExpect(status().isBadRequest());
		add(host.token(), room.roomId(), """
			{"name":"노가리","stationId":%d,"category":"CAFE"}""".formatted(yeoksamStation))
			.andExpect(status().isBadRequest());
		assertThat(candidateCount()).isZero();
	}

	@Test
	void 없는_음식점_폐업한_음식점_없는_역은_404다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		PlaceFixtures.close(jdbcTemplate, gangnamGrill);

		add(host.token(), room.roomId(), "{\"restaurantId\":999999}")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESTAURANT_404"));
		add(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(gangnamGrill))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESTAURANT_404"));
		add(host.token(), room.roomId(), "{\"name\":\"노가리\",\"stationId\":999999,\"category\":\"PUB\"}")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("TRANSIT_404_1"));
	}

	@Test
	void 같은_가게는_한_번만_올리고_삭제한_뒤에는_다시_올릴_수_있다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long candidateId = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));

		add(guest.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_4"));

		remove(host.token(), room.roomId(), candidateId).andExpect(status().isOk());
		add(guest.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill))
			.andExpect(status().isCreated());

		// 직접 입력은 같은 이름이어도 막지 않는다
		String manual = "{\"name\":\"노가리\",\"stationId\":%d,\"category\":\"PUB\"}".formatted(yeoksamStation);
		add(host.token(), room.roomId(), manual).andExpect(status().isCreated());
		add(host.token(), room.roomId(), manual).andExpect(status().isCreated());
		assertThat(candidateCount()).isEqualTo(3);
	}

	@Test
	void 다른_회식의_같은_가게는_따로_올릴_수_있다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		CreateRoomResponse other = createRoom(RoomType.FLASH);

		add(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill)).andExpect(status().isCreated());
		add(host.token(), other.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill)).andExpect(status().isCreated());
	}

	@Test
	void 공식_회식은_방장만_후보를_올리고_지운다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.OFFICIAL);
		long candidateId = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));

		list(guest.token(), room.roomId())
			.andExpect(jsonPath("$.data.canAdd").value(false))
			.andExpect(jsonPath("$.data.candidates[0].canDelete").value(false))
			.andExpect(jsonPath("$.data.candidates[0].addedBy.me").value(false));
		add(guest.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(gangnamGrill))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		remove(guest.token(), room.roomId(), candidateId)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("ROOM_403_2"));
		assertThat(candidateCount()).isEqualTo(1);
	}

	@Test
	void 번개는_누구나_올리고_내가_올린_후보만_지운다_방장은_전부_지운다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long hostCandidate = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));
		long guestCandidate = addAndGetId(guest.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(gangnamGrill));
		long leeCandidate = addAndGetId(lee.token(), room.roomId(),
			"{\"name\":\"노가리\",\"stationId\":%d,\"category\":\"PUB\"}".formatted(yeoksamStation));

		// 김팀장에게는 자기 후보만 삭제 버튼이 보인다 (같은 표 수면 먼저 올린 순)
		list(guest.token(), room.roomId())
			.andExpect(jsonPath("$.data.canAdd").value(true))
			.andExpect(jsonPath("$.data.candidates[*].canDelete", contains(false, true, false)));
		remove(guest.token(), room.roomId(), hostCandidate)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("VOTE_403_1"));
		remove(guest.token(), room.roomId(), guestCandidate).andExpect(status().isOk());

		// 방장은 남이 올린 후보도 지운다
		list(host.token(), room.roomId()).andExpect(jsonPath("$.data.candidates[*].canDelete", contains(true, true)));
		remove(host.token(), room.roomId(), leeCandidate)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates[*].name", contains("역삼 숯불갈비")));
	}

	@Test
	void 확정된_회식의_장소는_삭제할_수_없고_회식_정보에_이름이_나온다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long candidateId = addAndGetId(host.token(), room.roomId(),
			"{\"name\":\"을지로 노가리\",\"stationId\":%d,\"category\":\"PUB\"}".formatted(yeoksamStation));
		jdbcTemplate.update("UPDATE rooms SET confirmed_venue_id = ? WHERE id = ?", candidateId, room.roomId());

		list(host.token(), room.roomId())
			.andExpect(jsonPath("$.data.candidates[0].confirmed").value(true))
			.andExpect(jsonPath("$.data.candidates[0].canDelete").value(false));
		remove(host.token(), room.roomId(), candidateId)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_6"));
		// 직접 입력한 장소도 확정되면 회식 정보에 이름이 나온다
		mockMvc.perform(get("/api/rooms/{roomId}", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(jsonPath("$.data.confirmedPlaceName").value("을지로 노가리"));
	}

	@Test
	void 여러_후보에_투표하고_표_많은_순으로_보인다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long first = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));
		long second = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(gangnamGrill));

		vote(guest.token(), room.roomId(), second).andExpect(status().isOk());
		vote(guest.token(), room.roomId(), first).andExpect(status().isOk());
		vote(lee.token(), room.roomId(), second)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates[*].name", contains("강남 막창", "역삼 숯불갈비")))
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(2))
			// 투표한 멤버는 방장 먼저 → 참여한 순서
			.andExpect(jsonPath("$.data.candidates[0].voters[*].name", contains("김팀장", "이과장")))
			.andExpect(jsonPath("$.data.candidates[0].votedByMe").value(true))
			.andExpect(jsonPath("$.data.candidates[1].votedByMe").value(false));

		list(guest.token(), room.roomId())
			.andExpect(jsonPath("$.data.candidates[*].votedByMe", contains(true, true)));
	}

	@Test
	void 같은_후보에_다시_투표해도_한_표이고_취소는_여러_번_해도_된다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long candidateId = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));

		vote(guest.token(), room.roomId(), candidateId).andExpect(status().isOk());
		vote(guest.token(), room.roomId(), candidateId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(1));

		cancel(guest.token(), room.roomId(), candidateId)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(0))
			.andExpect(jsonPath("$.data.candidates[0].votedByMe").value(false));
		cancel(guest.token(), room.roomId(), candidateId).andExpect(status().isOk());
	}

	@Test
	void 불참_중에는_투표할_수_없고_불참_멤버의_표는_세지_않는다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long candidateId = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));
		vote(guest.token(), room.roomId(), candidateId).andExpect(status().isOk());

		setAttending(guest, room, false);
		list(host.token(), room.roomId())
			.andExpect(jsonPath("$.data.voterCount").value(2))
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(0));
		list(guest.token(), room.roomId()).andExpect(jsonPath("$.data.canVote").value(false));
		vote(guest.token(), room.roomId(), candidateId)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_3"));
		cancel(guest.token(), room.roomId(), candidateId)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VOTE_409_3"));

		// 다시 참석하면 보관한 표를 다시 센다
		setAttending(guest, room, true);
		list(host.token(), room.roomId()).andExpect(jsonPath("$.data.candidates[0].voteCount").value(1));
	}

	@Test
	void 회식방에서_나가면_내_장소_투표는_지우고_올린_후보는_남긴다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		long guestCandidate = addAndGetId(guest.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));
		vote(guest.token(), room.roomId(), guestCandidate).andExpect(status().isOk());
		vote(host.token(), room.roomId(), guestCandidate).andExpect(status().isOk());

		roomService.leave(guest.userId(), room.roomId());

		assertThat(jdbcTemplate.queryForObject(
			"SELECT count(*) FROM venue_votes v JOIN room_members m ON m.id = v.room_member_id WHERE m.user_id = ?",
			Long.class, guest.userId())).isZero();
		list(host.token(), room.roomId())
			.andExpect(jsonPath("$.data.candidates[0].voteCount").value(1))
			.andExpect(jsonPath("$.data.candidates[0].addedBy.name").value("김팀장"));
	}

	@Test
	void 다른_회식의_후보나_삭제한_후보는_404다() throws Exception {
		CreateRoomResponse room = createRoom(RoomType.FLASH);
		CreateRoomResponse other = createRoom(RoomType.FLASH);
		long otherCandidate = addAndGetId(host.token(), other.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill));
		long deleted = addAndGetId(host.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(gangnamGrill));
		remove(host.token(), room.roomId(), deleted).andExpect(status().isOk());

		for (long candidateId : List.of(otherCandidate, deleted)) {
			vote(host.token(), room.roomId(), candidateId)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("VOTE_404_2"));
			remove(host.token(), room.roomId(), candidateId)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("VOTE_404_2"));
		}
	}

	@Test
	void 참여하지_않은_사람은_404이고_토큰이_없으면_401이다() throws Exception {
		CreateRoomResponse room = roomService.create(host.userId(), roomRequest(RoomType.FLASH));
		CreateUserResponse outsider = createUser("최사원");

		list(outsider.token(), room.roomId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		add(outsider.token(), room.roomId(), "{\"restaurantId\":%d}".formatted(yeoksamGrill))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates", room.roomId()))
			.andExpect(status().isUnauthorized());
	}

	private CreateUserResponse createUser(String name) {
		return userService.create(new CreateUserRequest(name, null, null, null, null, null, null, null, null), "JUnit");
	}

	/** 방장(박대리) + 김팀장 + 이과장이 참여한 회식 */
	private CreateRoomResponse createRoom(RoomType type) {
		CreateRoomResponse room = roomService.create(host.userId(), roomRequest(type));
		JoinRoomRequest join = new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null);
		roomService.join(guest.userId(), room.code(), join);
		roomService.join(lee.userId(), room.code(), join);
		return room;
	}

	private static CreateRoomRequest roomRequest(RoomType type) {
		return new CreateRoomRequest(type, "송년회", TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY,
			LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null);
	}

	private void setAttending(CreateUserResponse user, CreateRoomResponse room, boolean attending) {
		roomService.updateMyMembership(user.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, attending));
	}

	private long candidateCount() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM venue_candidates WHERE deleted_at IS NULL", Long.class);
	}

	/** 후보를 올리고 새 후보의 ID를 돌려준다 (가장 최근에 올린 후보) */
	private long addAndGetId(String token, Long roomId, String body) throws Exception {
		add(token, roomId, body).andExpect(status().isCreated());
		return jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates WHERE room_id = ?", Long.class, roomId);
	}

	private ResultActions list(String token, Long roomId) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions add(String token, Long roomId, String body) throws Exception {
		return mockMvc.perform(post("/api/rooms/{roomId}/venue-candidates", roomId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private ResultActions remove(String token, Long roomId, Long candidateId) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/venue-candidates/{candidateId}", roomId, candidateId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions vote(String token, Long roomId, Long candidateId) throws Exception {
		return mockMvc.perform(put("/api/rooms/{roomId}/venue-candidates/{candidateId}/votes/me", roomId, candidateId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions cancel(String token, Long roomId, Long candidateId) throws Exception {
		return mockMvc.perform(delete("/api/rooms/{roomId}/venue-candidates/{candidateId}/votes/me", roomId, candidateId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
