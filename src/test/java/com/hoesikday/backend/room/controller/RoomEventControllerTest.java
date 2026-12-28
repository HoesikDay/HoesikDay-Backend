package com.hoesikday.backend.room.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.dto.UpdateRoomRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.room.realtime.RoomEventHub;
import com.hoesikday.backend.room.service.RoomConfirmationService;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.dto.UpdateMyInfoRequest;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.entity.VoteAnswer;
import com.hoesikday.backend.vote.service.DateVoteService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 회식방 실시간 구독(SSE)을 실제 PostgreSQL 컨테이너로 확인. MockMvc로 구독하면 이벤트가 응답 본문에 누적.
 * 서비스 트랜잭션이 커밋되어야 이벤트가 나가므로 테스트 메서드에는 트랜잭션 미사용
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomEventControllerTest {

	private static final JoinRoomRequest JOIN =
		new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null);

	@Autowired
	private MeterRegistry meterRegistry;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	@Autowired
	private RoomService roomService;

	@Autowired
	private RoomConfirmationService roomConfirmationService;

	@Autowired
	private DateVoteService dateVoteService;

	@Autowired
	private VenueVoteService venueVoteService;

	@Autowired
	private RoomEventHub roomEventHub;

	private long station;
	private CreateUserResponse host;
	private CreateUserResponse member;
	private CreateRoomResponse room;
	/** 다른 회식 (방장 = member) */
	private CreateRoomResponse otherRoom;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		station = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		host = createUser("박대리");
		member = createUser("김사원");
		room = createRoom(host, RoomType.OFFICIAL, "송년회");
		roomService.join(member.userId(), room.code(), JOIN);
		otherRoom = createRoom(member, RoomType.FLASH, "번개");
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
	}

	@Test
	void 참여_중인_회식만_구독할_수_있고_연결되면_CONNECTED를_받는다() throws Exception {
		MvcResult subscription = subscribe(host, room);
		assertThat(subscription.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
		assertThat(events(subscription)).containsExactly("CONNECTED");
		assertThat(subscription.getResponse().getContentAsString()).contains("data: {\"type\":\"CONNECTED\"}");

		CreateUserResponse stranger = createUser("외부인");
		mockMvc.perform(get("/api/rooms/{roomId}/events", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + stranger.token()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		mockMvc.perform(get("/api/rooms/{roomId}/events", room.roomId()))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void 회식방이_바뀌면_그_방_구독자_모두에게_바뀐_종류를_보내고_다른_방에는_보내지_않는다() throws Exception {
		MvcResult hostTab = subscribe(host, room);
		MvcResult memberTab = subscribe(member, room);
		MvcResult memberSecondTab = subscribe(member, room);
		MvcResult otherRoomTab = subscribe(member, otherRoom);

		UpdateRoomRequest rename = new UpdateRoomRequest();
		rename.setTitle("연말 송년회");
		roomService.update(host.userId(), room.roomId(), rename);
		roomService.changeRequired(host.userId(), room.roomId(), memberId(member), true);
		roomService.updateMyMembership(member.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, false, null));
		LocalDate date = LocalDate.now().plusDays(7);
		dateVoteService.addDateOption(host.userId(), room.roomId(), date);
		long dateOptionId = jdbcTemplate.queryForObject("SELECT max(id) FROM date_options", Long.class);
		dateVoteService.vote(member.userId(), room.roomId(), dateOptionId, VoteAnswer.YES);
		venueVoteService.addCandidate(host.userId(), room.roomId(),
			new AddVenueCandidateRequest(null, "역삼 곱창", station, RestaurantCategory.MEAT, null, null));
		long candidateId = jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
		venueVoteService.vote(member.userId(), room.roomId(), candidateId);
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, candidateId);
		roomConfirmationService.cancel(host.userId(), room.roomId());

		// 바꾼 본인과 다른 탭에도 같은 순서로 전송
		String[] expected = {"CONNECTED", "ROOM_UPDATED", "ROOM_UPDATED", "MEMBERS_CHANGED", "DATE_OPTIONS_CHANGED",
			"DATE_OPTIONS_CHANGED", "VENUE_CANDIDATES_CHANGED", "VENUE_CANDIDATES_CHANGED", "CONFIRMATION_CHANGED",
			"CONFIRMATION_CHANGED"};
		assertThat(events(hostTab)).containsExactly(expected);
		assertThat(events(memberTab)).containsExactly(expected);
		assertThat(events(memberSecondTab)).containsExactly(expected);
		assertThat(events(otherRoomTab)).containsExactly("CONNECTED");
	}

	@Test
	void 실패한_요청은_이벤트를_보내지_않는다() throws Exception {
		MvcResult hostTab = subscribe(host, room);

		UpdateRoomRequest rename = new UpdateRoomRequest();
		rename.setTitle("몰래 바꾸기");
		// 방장이 아니면 403
		assertThatThrownBy(() -> roomService.update(member.userId(), room.roomId(), rename))
			.isInstanceOf(RoomException.class);
		// 지난 날짜는 400
		assertThatThrownBy(() -> dateVoteService.addDateOption(host.userId(), room.roomId(),
			LocalDate.now().minusDays(1))).isInstanceOf(RuntimeException.class);

		assertThat(events(hostTab)).containsExactly("CONNECTED");
	}

	@Test
	void 참여와_나가기를_알리고_나간_사람의_연결은_닫는다() throws Exception {
		MvcResult hostTab = subscribe(host, room);
		MvcResult memberTab = subscribe(member, room);
		assertThat(roomEventHub.connectionCount(room.roomId())).isEqualTo(2);

		CreateUserResponse newcomer = createUser("이과장");
		roomService.join(newcomer.userId(), room.code(), JOIN);
		roomService.leave(member.userId(), room.roomId());
		// 나간 뒤의 변경은 나간 사람에게 보내지 않음
		UpdateRoomRequest rename = new UpdateRoomRequest();
		rename.setTitle("연말 송년회");
		roomService.update(host.userId(), room.roomId(), rename);

		assertThat(events(hostTab)).containsExactly("CONNECTED", "MEMBERS_CHANGED", "MEMBERS_CHANGED", "ROOM_UPDATED");
		assertThat(events(memberTab)).containsExactly("CONNECTED", "MEMBERS_CHANGED", "MEMBERS_CHANGED");
		assertThat(roomEventHub.connectionCount(room.roomId())).isEqualTo(1);
	}

	@Test
	void 모든_회식방의_연결_수를_지표로_보여준다() throws Exception {
		double before = connections();

		subscribe(host, room);
		subscribe(member, room);
		assertThat(connections() - before).isEqualTo(2);

		roomService.leave(member.userId(), room.roomId());
		// MockMvc에는 실제 연결이 없어 닫힌 연결은 다음 전송 때 정리
		roomEventHub.heartbeat();
		assertThat(connections() - before).isEqualTo(1);
	}

	private double connections() {
		return meterRegistry.get("hoesikday.sse.connections").gauge().value();
	}

	@Test
	void 회식방을_삭제하면_ROOM_DELETED를_보내고_연결을_모두_닫는다() throws Exception {
		MvcResult hostTab = subscribe(host, room);
		MvcResult memberTab = subscribe(member, room);

		roomService.delete(host.userId(), room.roomId());

		assertThat(events(hostTab)).containsExactly("CONNECTED", "ROOM_DELETED");
		assertThat(events(memberTab)).containsExactly("CONNECTED", "ROOM_DELETED");
		assertThat(roomEventHub.connectionCount(room.roomId())).isZero();
	}

	@Test
	void 내_정보를_바꾸면_내가_참여_중인_회식방_모두에_알린다() throws Exception {
		MvcResult roomTab = subscribe(host, room);
		MvcResult otherRoomTab = subscribe(member, otherRoom);

		UpdateMyInfoRequest rename = new UpdateMyInfoRequest();
		rename.setName("김주임");
		userService.updateMyInfo(member.userId(), rename);

		assertThat(events(roomTab)).containsExactly("CONNECTED", "MEMBERS_CHANGED");
		assertThat(events(otherRoomTab)).containsExactly("CONNECTED", "MEMBERS_CHANGED");
	}

	@Test
	void 끊긴_연결은_목록에서_빼고_다른_연결에는_계속_보낸다() throws Exception {
		MvcResult hostTab = subscribe(host, room);
		// 이미 끝난 연결 (보내면 IllegalStateException)
		roomEventHub.subscribe(room.roomId(), member.userId()).complete();
		assertThat(roomEventHub.connectionCount(room.roomId())).isEqualTo(2);

		roomEventHub.heartbeat();
		UpdateRoomRequest rename = new UpdateRoomRequest();
		rename.setTitle("연말 송년회");
		roomService.update(host.userId(), room.roomId(), rename);

		assertThat(hostTab.getResponse().getContentAsString()).contains(":heartbeat");
		assertThat(events(hostTab)).containsExactly("CONNECTED", "ROOM_UPDATED");
		assertThat(roomEventHub.connectionCount(room.roomId())).isEqualTo(1);
	}

	/** 연결 시간이 다 되면 서버 오류(ERROR 로그) 없이 정상 종료 */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void 연결_시간이_다_되면_오류_없이_연결을_닫고_목록에서_뺀다(CapturedOutput output) throws Exception {
		MvcResult hostTab = subscribe(host, room);
		assertThat(roomEventHub.connectionCount(room.roomId())).isEqualTo(1);

		// 서블릿 컨테이너(Tomcat)의 타임아웃 알림과 동일
		MockAsyncContext asyncContext = (MockAsyncContext) hostTab.getRequest().getAsyncContext();
		for (AsyncListener listener : asyncContext.getListeners()) {
			listener.onTimeout(new AsyncEvent(asyncContext));
		}
		mockMvc.perform(asyncDispatch(hostTab)).andExpect(status().isOk());

		assertThat(roomEventHub.connectionCount(room.roomId())).isZero();
		assertThat(events(hostTab)).containsExactly("CONNECTED");
		assertThat(output).doesNotContain("AsyncRequestTimeoutException");
		assertThat(output).doesNotContain("Spring MVC 처리 중 서버 오류");
	}

	private MvcResult subscribe(CreateUserResponse user, CreateRoomResponse target) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/events", target.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token()))
			.andExpect(request().asyncStarted())
			.andReturn();
	}

	/** 응답 본문에 쌓인 이벤트 이름들 (순서대로) */
	private static String[] events(MvcResult subscription) throws Exception {
		Matcher matcher = Pattern.compile("^event:(\\w+)$", Pattern.MULTILINE)
			.matcher(subscription.getResponse().getContentAsString());
		return matcher.results().map(result -> result.group(1)).toArray(String[]::new);
	}

	private long memberId(CreateUserResponse user) {
		return jdbcTemplate.queryForObject("SELECT id FROM room_members WHERE room_id = ? AND user_id = ?",
			Long.class, room.roomId(), user.userId());
	}

	private CreateRoomResponse createRoom(CreateUserResponse owner, RoomType type, String title) {
		return roomService.create(owner.userId(), new CreateRoomRequest(type, title, TestAddresses.GANGNAM,
			TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
	}

	private CreateUserResponse createUser(String name) {
		return userService.create(new CreateUserRequest(name, null, null, null, null, null, null, null, null),
			"JUnit");
	}
}
