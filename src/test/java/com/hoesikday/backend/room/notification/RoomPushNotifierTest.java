package com.hoesikday.backend.room.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.push.client.PushTarget;
import com.hoesikday.backend.push.client.WebPushClient;
import com.hoesikday.backend.push.crypto.EcKeys;
import com.hoesikday.backend.push.dto.PushSubscriptionRequest;
import com.hoesikday.backend.push.service.PushMessage;
import com.hoesikday.backend.push.service.PushSubscriptionService;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.notification.RoomPushNotifier.Notification;
import com.hoesikday.backend.room.service.RoomConfirmationService;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.service.DateVoteService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.ECPublicKey;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

/**
 * 회식 알림을 실제 DB와 함께 확인한다. 푸시 서버 호출({@link WebPushClient})만 가짜로 바꿔 누구에게 무엇이 갔는지 본다.
 * 알림은 전용 스레드에서 가므로 Mockito {@code timeout()}으로 기다린다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RoomPushNotifierTest {

	private static final JoinRoomRequest JOIN =
		new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null);
	private static final long WAIT_MS = 3_000;

	@MockitoBean
	private WebPushClient webPushClient;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private JsonMapper jsonMapper;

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
	private PushSubscriptionService pushSubscriptionService;

	@Autowired
	private RoomPushNotifier notifier;

	private CreateUserResponse host;
	private CreateUserResponse member;
	/** 불참으로 바꾼 멤버 */
	private CreateUserResponse absentee;
	/** 다른 회식에만 있는 사람 */
	private CreateUserResponse stranger;
	private CreateRoomResponse room;
	private LocalDate date;
	private long dateOptionId;
	/** 다음 날 후보 (확정을 바꿀 때. 확정된 동안은 후보를 추가할 수 없어 미리 만든다) */
	private long nextDayOptionId;
	private long venueId;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		when(webPushClient.send(any(), any())).thenReturn(201);
		long station = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		host = subscribedUser("박대리");
		member = subscribedUser("김사원");
		absentee = subscribedUser("이과장");
		stranger = subscribedUser("최부장");
		room = createRoom(host, "송년회");
		roomService.join(member.userId(), room.code(), JOIN);
		roomService.join(absentee.userId(), room.code(), JOIN);
		roomService.updateMyMembership(absentee.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, false));
		createRoom(stranger, "다른 회식");

		date = LocalDate.now(TimeConfig.KOREA).plusDays(3);
		dateOptionId = addDateOption(date);
		nextDayOptionId = addDateOption(date.plusDays(1));
		venueVoteService.addCandidate(host.userId(), room.roomId(),
			new AddVenueCandidateRequest(null, "역삼 숯불갈비", station, RestaurantCategory.MEAT, null, null));
		venueId = jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
	}

	@Test
	void 확정하면_방장을_뺀_멤버_모두에게_알린다() throws Exception {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);

		// 불참 멤버도 확정 소식은 받는다. 방장(확정한 사람)과 다른 회식 사람은 받지 않는다
		assertThat(sentTo(2)).containsExactlyInAnyOrder(endpoint(member), endpoint(absentee));
		PushMessage message = lastMessage();
		assertThat(message.title()).isEqualTo("송년회 확정");
		assertThat(message.body()).isEqualTo(
			date.format(DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)) + " 19:00 · 역삼 숯불갈비");
		assertThat(message.url()).isEqualTo("/meetings/" + room.roomId());
		assertThat(message.tag()).isEqualTo("room-" + room.roomId());
	}

	@Test
	void 확정을_바꾸거나_취소하면_알리고_바뀐_게_없으면_알리지_않는다() throws Exception {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		sentTo(2);
		clearInvocations(webPushClient);

		// 같은 날짜·장소로 다시 확정: 알리지 않는다
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		verify(webPushClient, after(500).never()).send(any(), any());

		roomConfirmationService.confirm(host.userId(), room.roomId(), nextDayOptionId, venueId);
		assertThat(sentTo(2)).containsExactlyInAnyOrder(endpoint(member), endpoint(absentee));
		assertThat(lastMessage().title()).isEqualTo("송년회 일정이 바뀌었어요");
		clearInvocations(webPushClient);

		roomConfirmationService.cancel(host.userId(), room.roomId());
		assertThat(sentTo(2)).containsExactlyInAnyOrder(endpoint(member), endpoint(absentee));
		assertThat(lastMessage().title()).isEqualTo("송년회 확정이 취소됐어요");
		assertThat(lastMessage().body()).isEqualTo("날짜·장소 투표가 다시 열렸어요");
		clearInvocations(webPushClient);

		// 확정 전에 취소: 취소된 게 없으니 알리지 않는다
		roomConfirmationService.cancel(host.userId(), room.roomId());
		verify(webPushClient, after(500).never()).send(any(), any());
	}

	@Test
	void 실패한_확정은_알리지_않는다() {
		// 방장이 아니면 403
		assertThatThrownBy(() -> roomConfirmationService.confirm(member.userId(), room.roomId(), dateOptionId, venueId))
			.isInstanceOf(RuntimeException.class);

		verify(webPushClient, after(500).never()).send(any(), any());
	}

	@Test
	void 푸시_서버가_만료됐다고_하면_구독을_지우고_다른_사람에게는_계속_보낸다() throws Exception {
		when(webPushClient.send(any(), any())).thenAnswer(invocation ->
			invocation.<PushTarget>getArgument(0).endpoint().equals(endpoint(member)) ? 410 : 201);

		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);

		assertThat(sentTo(2)).containsExactlyInAnyOrder(endpoint(member), endpoint(absentee));
		waitUntil(() -> subscriptionCount(member) == 0);
		assertThat(subscriptionCount(absentee)).isEqualTo(1);
	}

	@Test
	void 시작_3시간_전에_참석_멤버에게_한_번만_리마인드한다() throws Exception {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		sentTo(2);
		clearInvocations(webPushClient);
		LocalDateTime startAt = date.atTime(19, 0);

		assertThat(notifier.remind(startAt.minusHours(3).minusMinutes(1))).isEmpty();
		List<Notification> due = notifier.remind(startAt.minusHours(3));
		assertThat(notifier.remind(startAt.minusHours(2))).isEmpty();

		// 방장도 받고, 불참 멤버는 받지 않는다
		assertThat(due).singleElement().satisfies(notification -> {
			assertThat(notification.userIds()).containsExactlyInAnyOrder(host.userId(), member.userId());
			assertThat(notification.message().title()).isEqualTo("송년회 곧 시작해요");
		});
		assertThat(sentTo(2)).containsExactlyInAnyOrder(endpoint(host), endpoint(member));
	}

	@Test
	void 확정을_바꾸면_새_일정으로_다시_리마인드한다() {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		assertThat(notifier.remind(date.atTime(16, 0))).hasSize(1);

		roomConfirmationService.confirm(host.userId(), room.roomId(), nextDayOptionId, venueId);

		assertThat(notifier.remind(date.atTime(16, 30))).isEmpty();
		assertThat(notifier.remind(date.plusDays(1).atTime(16, 30))).hasSize(1);
	}

	@Test
	void 시작_3시간_안쪽에_확정했거나_이미_시작했으면_리마인드하지_않는다() {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		LocalDateTime startAt = date.atTime(19, 0);
		jdbcTemplate.update("UPDATE rooms SET confirmed_at = ? WHERE id = ?", startAt.minusHours(1), room.roomId());

		assertThat(notifier.remind(startAt.minusMinutes(30))).isEmpty();
		// 처리했다고 남겨서 다음 번에도 보지 않는다
		assertThat(jdbcTemplate.queryForObject("SELECT reminded_at FROM rooms WHERE id = ?", LocalDateTime.class,
			room.roomId())).isEqualTo(startAt.minusMinutes(30));

		roomConfirmationService.confirm(host.userId(), room.roomId(), nextDayOptionId, venueId);
		// 서버가 꺼져 있어 시작 시각이 지났으면 보내지 않는다
		assertThat(notifier.remind(date.plusDays(1).atTime(19, 0))).isEmpty();
	}

	@Test
	void 삭제한_회식은_리마인드하지_않는다() {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		roomService.delete(host.userId(), room.roomId());

		assertThat(notifier.remind(date.atTime(16, 0))).isEmpty();
	}

	/** 알림이 정확히 {@code count}번 갈 때까지 기다리고, 받은 구독 주소들을 돌려준다 */
	private List<String> sentTo(int count) {
		ArgumentCaptor<PushTarget> targets = ArgumentCaptor.forClass(PushTarget.class);
		verify(webPushClient, timeout(WAIT_MS).times(count)).send(targets.capture(), any());
		verify(webPushClient, after(300).times(count)).send(any(), any());
		return targets.getAllValues().stream().map(PushTarget::endpoint).toList();
	}

	private PushMessage lastMessage() {
		ArgumentCaptor<byte[]> payloads = ArgumentCaptor.forClass(byte[].class);
		verify(webPushClient, timeout(WAIT_MS).atLeastOnce()).send(any(), payloads.capture());
		return jsonMapper.readValue(new String(payloads.getValue(), StandardCharsets.UTF_8), PushMessage.class);
	}

	private long addDateOption(LocalDate optionDate) {
		dateVoteService.addDateOption(host.userId(), room.roomId(), optionDate);
		return jdbcTemplate.queryForObject("SELECT max(id) FROM date_options", Long.class);
	}

	private int subscriptionCount(CreateUserResponse user) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM push_subscriptions WHERE user_id = ?", Integer.class,
			user.userId());
	}

	private static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
		long deadline = System.currentTimeMillis() + WAIT_MS;
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > deadline) {
				throw new AssertionError("기다린 조건이 되지 않았습니다.");
			}
			Thread.sleep(50);
		}
	}

	private static String endpoint(CreateUserResponse user) {
		return "https://fcm.googleapis.com/fcm/send/user-" + user.userId();
	}

	private CreateUserResponse subscribedUser(String name) {
		CreateUserResponse user = userService.create(
			new CreateUserRequest(name, null, null, null, null, null, null, null, null), "JUnit");
		String p256dh = EcKeys.encodeBase64Url(EcKeys.encode((ECPublicKey) EcKeys.generate().getPublic()));
		pushSubscriptionService.subscribe(user.userId(), new PushSubscriptionRequest(endpoint(user),
			new PushSubscriptionRequest.Keys(p256dh, "tBHItJI5svbpez7KI4CCXg")));
		return user;
	}

	private CreateRoomResponse createRoom(CreateUserResponse owner, String title) {
		return roomService.create(owner.userId(), new CreateRoomRequest(RoomType.OFFICIAL, title, TestAddresses.GANGNAM,
			TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
	}
}
