package com.hoesikday.backend.route.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomConfirmationService;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Fare;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Path;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Route;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.RouteProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Stop;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import com.hoesikday.backend.support.FakeKakaoTaxiFareConfiguration;
import com.hoesikday.backend.support.FakeKakaoTaxiFareConfiguration.FakeKakaoTaxiFareClient;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration.Call;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration.FakeKakaoTransitClient;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.service.DateVoteService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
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

/**
 * 확정 탭 가는 길 API를 실제 PostgreSQL 컨테이너와 가짜 카카오 클라이언트로 확인 (캐시 미사용).
 * 회식 회사(테헤란로 152)는 (37.50002, 127.03651), 확정 장소 "역삼 숯불갈비"는 (37.5003, 127.0368).
 * 좌표 변환으로 끝자리가 달라질 수 있어 링크는 앞자리만 확인
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RouteControllerTest {

	private static final double NEAR = 0.0001;
	private static final double GRILL_LAT = 37.5003;
	private static final double GRILL_LNG = 127.0368;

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
	private DateVoteService dateVoteService;

	@Autowired
	private VenueVoteService venueVoteService;

	@Autowired
	private RoomConfirmationService roomConfirmationService;

	@Autowired
	private FakeKakaoTransitClient kakao;

	@Autowired
	private FakeKakaoTaxiFareClient taxi;

	/** 방장: 집 = 교대(근처역) */
	private CreateUserResponse host;
	/** 집 = 판교 주소 */
	private CreateUserResponse pangyoHome;
	/** 집 정보 없음 */
	private CreateUserResponse noHome;

	private CreateRoomResponse room;
	private long dateOptionId;
	private long grillCandidate;
	private long gyodaeCandidate;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		kakao.reset();
		taxi.reset();
		long gyodae = PlaceFixtures.station(jdbcTemplate, "교대", "2호선", 37.4934, 127.0140);

		host = createUser("박대리", gyodae, null, null);
		pangyoHome = createUser("김팀장", null, TestAddresses.PANGYO, TestAddresses.PANGYO_KEY);
		noHome = createUser("이과장", null, null, null);
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		JoinRoomRequest join = new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null);
		roomService.join(pangyoHome.userId(), room.code(), join);
		roomService.join(noHome.userId(), room.code(), join);

		long grill = PlaceFixtures.restaurant(jdbcTemplate, "역삼 숯불갈비", "MEAT", null, GRILL_LAT, GRILL_LNG);
		grillCandidate = addCandidate(new AddVenueCandidateRequest(grill, null, null, null, null, null));
		gyodaeCandidate = addCandidate(new AddVenueCandidateRequest(null, "교대 이자카야", gyodae,
			RestaurantCategory.PUB, null, null));
		dateOptionId = dateVoteService.addDateOption(host.userId(), room.roomId(), LocalDate.now().plusDays(7))
			.options().getFirst().dateOptionId();
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, grillCandidate);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		kakao.reset();
		taxi.reset();
	}

	@Test
	void 회사에서_가기는_내_출발_회사에서_확정_장소까지_짧은_순으로_준다() throws Exception {
		kakao.respondWith(List.of(
			route("BUS", 1500, 1, bus("146", "간선", 1500, "역삼역", "강남역")),
			route("SUBWAY", 600, 0, subway("2호선", "일반", 600, "역삼", "강남"))));

		routes(host.token(), "PLACE")
			.andExpect(status().isOk())
			// 링크: 회사 → 가게 이름, 좌표
			.andExpect(jsonPath("$.data.mapUrl").value(matchesPattern(
				"https://map\\.kakao\\.com/link/by/traffic/%ED%9A%8C%EC%82%AC,37\\.5000\\d*,127\\.0365\\d*/"
					+ "%EC%97%AD%EC%82%BC%20%EC%88%AF%EB%B6%88%EA%B0%88%EB%B9%84,37\\.5003\\d*,127\\.0368\\d*")))
			.andExpect(jsonPath("$.data.routes.length()").value(2))
			.andExpect(jsonPath("$.data.routes[0].type").value("SUBWAY"))
			.andExpect(jsonPath("$.data.routes[0].minutes").value(10))
			.andExpect(jsonPath("$.data.routes[0].fare.min").value(1500))
			.andExpect(jsonPath("$.data.routes[0].fare.max").value(1500))
			.andExpect(jsonPath("$.data.routes[0].legs[0].kind").value("SUBWAY"))
			.andExpect(jsonPath("$.data.routes[0].legs[0].lineName").value("2호선"))
			.andExpect(jsonPath("$.data.routes[0].legs[0].boardStop").value("역삼"))
			.andExpect(jsonPath("$.data.routes[0].legs[0].alightStop").value("강남"))
			.andExpect(jsonPath("$.data.routes[0].legs[0].stopCount").value(1))
			.andExpect(jsonPath("$.data.routes[1].type").value("BUS"))
			.andExpect(jsonPath("$.data.routes[1].minutes").value(25));

		Call call = onlyCall();
		assertNear(call.from(), 37.50002, 127.03651);
		assertNear(call.to(), GRILL_LAT, GRILL_LNG);
	}

	@Test
	void 회사에서_가기는_내가_이_회식에서_고른_출발_회사에서_출발한다() throws Exception {
		roomService.updateMyMembership(pangyoHome.userId(), room.roomId(),
			new UpdateMyMembershipRequest(TestAddresses.PANGYO, TestAddresses.PANGYO_KEY, null, null));

		routes(pangyoHome.token(), "PLACE").andExpect(status().isOk());

		// 회식 회사(강남 37.50002)가 아닌 판교(위도 37.4 근처)
		assertThat(onlyCall().from().latitude()).isLessThan(37.45);
	}

	@Test
	void 집에_가기는_확정_장소에서_근처역으로_등록한_집_역까지다() throws Exception {
		routes(host.token(), "HOME")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.routes.length()").value(0))
			.andExpect(jsonPath("$.data.mapUrl").value(matchesPattern(
				"https://map\\.kakao\\.com/link/by/traffic/%EC%97%AD%EC%82%BC%20%EC%88%AF%EB%B6%88%EA%B0%88%EB%B9%84,"
					+ "37\\.5003\\d*,127\\.0368\\d*/%EC%A7%91,37\\.4934\\d*,127\\.014\\d*")));

		Call call = onlyCall();
		assertNear(call.from(), GRILL_LAT, GRILL_LNG);
		assertNear(call.to(), 37.4934, 127.0140);
	}

	@Test
	void 집에_가기는_주소로_등록한_집_좌표까지다() throws Exception {
		routes(pangyoHome.token(), "HOME").andExpect(status().isOk());

		assertNear(onlyCall().from(), GRILL_LAT, GRILL_LNG);
		assertThat(onlyCall().to().latitude()).isLessThan(37.45);
	}

	@Test
	void 집_정보가_없으면_집에_가기는_400이고_카카오를_부르지_않는다() throws Exception {
		routes(noHome.token(), "HOME")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ROUTE_400_1"));
		assertThat(kakao.calls()).isEmpty();

		// 회사에서 가는 길은 조회 가능
		routes(noHome.token(), "PLACE").andExpect(status().isOk());
	}

	@Test
	void 직접_입력한_장소는_고른_역_좌표로_찾는다() throws Exception {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, gyodaeCandidate);

		routes(noHome.token(), "PLACE").andExpect(status().isOk());

		assertNear(onlyCall().to(), 37.4934, 127.0140);
	}

	@Test
	void 확정_전이면_409이다() throws Exception {
		roomConfirmationService.cancel(host.userId(), room.roomId());

		routes(host.token(), "PLACE")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ROUTE_409"));
		assertThat(kakao.calls()).isEmpty();
	}

	@Test
	void 회식_날짜가_지났으면_409이고_카카오를_부르지_않는다() throws Exception {
		// 지난 날짜로는 확정할 수 없어 확정된 날짜를 직접 어제로 변경
		jdbcTemplate.update("UPDATE date_options SET date = ? WHERE id = ?", LocalDate.now().minusDays(1),
			dateOptionId);

		routes(host.token(), "HOME")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ROUTE_409_2"));
		assertThat(kakao.calls()).isEmpty();
	}

	@Test
	void 회식_당일에는_가는_길을_볼_수_있다() throws Exception {
		jdbcTemplate.update("UPDATE date_options SET date = ? WHERE id = ?", LocalDate.now(), dateOptionId);

		routes(host.token(), "HOME").andExpect(status().isOk());
	}

	@Test
	void 카카오_장애면_503이다() throws Exception {
		kakao.failNext();

		routes(host.token(), "PLACE")
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("ROUTE_503"));
	}

	@Test
	void 방향이_없거나_틀리면_400이다() throws Exception {
		mockMvc.perform(get("/api/rooms/{roomId}/routes", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));
		routes(host.token(), "OFFICE")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));
	}

	@Test
	void 참여_중이_아니면_404이다() throws Exception {
		CreateUserResponse stranger = createUser("외부인", null, null, null);

		routes(stranger.token(), "PLACE")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		assertThat(kakao.calls()).isEmpty();
	}

	@Test
	void 집에_가기는_회식이_끝나는_시각의_카카오_택시비를_준다() throws Exception {
		routes(host.token(), "HOME")
			.andExpect(status().isOk())
			// 19시 시작 2시간 → 21시 출발이라 할증 없음
			.andExpect(jsonPath("$.data.taxi.fare").value(FakeKakaoTaxiFareConfiguration.DEFAULT_FARE))
			.andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));

		assertThat(taxi.calls()).hasSize(1);
		FakeKakaoTaxiFareConfiguration.Call call = taxi.calls().getFirst();
		assertNear(call.from(), GRILL_LAT, GRILL_LNG);
		assertNear(call.to(), 37.4934, 127.0140);
		assertThat(call.departure()).isEqualTo(LocalDate.now().plusDays(7).atTime(21, 0));
	}

	@Test
	void 자정을_넘겨_끝나면_다음_날_출발로_부르고_심야_할증을_붙인다() throws Exception {
		jdbcTemplate.update("UPDATE rooms SET time_start = '22:00', duration = 'THREE_HOURS' WHERE id = ?",
			room.roomId());

		// 18,600 × 1.4 = 26,040 → 26,000
		routes(host.token(), "HOME")
			.andExpect(jsonPath("$.data.taxi.fare").value(26_000))
			.andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));
		assertThat(taxi.calls().getFirst().departure()).isEqualTo(LocalDate.now().plusDays(8).atTime(1, 0));
	}

	@Test
	void 카카오_택시비를_받지_못하면_추정으로_주고_경로는_그대로_준다() throws Exception {
		taxi.failAlways();

		// 역삼 숯불갈비 → 교대역 직선 2,153m × 1.3 → 5,800원 (21시, 할증 없음)
		routes(host.token(), "HOME")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.routes").isArray())
			.andExpect(jsonPath("$.data.taxi.fare").value(5_800))
			.andExpect(jsonPath("$.data.taxi.source").value("ESTIMATE"));
	}

	@Test
	void 시작_시간이_없으면_카카오를_부르지_않고_할증_없이_추정한다() throws Exception {
		jdbcTemplate.update("UPDATE rooms SET time_start = NULL WHERE id = ?", room.roomId());

		routes(host.token(), "HOME")
			.andExpect(jsonPath("$.data.taxi.fare").value(5_800))
			.andExpect(jsonPath("$.data.taxi.source").value("ESTIMATE"));
		assertThat(taxi.calls()).isEmpty();
	}

	@Test
	void 회식이_이미_끝났으면_카카오를_부르지_않는다() throws Exception {
		// 오늘 0시 시작 2시간 → 2시에 끝남. 카카오는 지난 출발 시각을 받지 않음
		assumeTrue(LocalTime.now(TimeConfig.KOREA).isAfter(LocalTime.of(2, 1)), "새벽 2시 전에는 아직 안 끝났다");
		jdbcTemplate.update("UPDATE date_options SET date = ? WHERE id = ?", LocalDate.now(TimeConfig.KOREA),
			dateOptionId);
		jdbcTemplate.update("UPDATE rooms SET time_start = '00:00' WHERE id = ?", room.roomId());

		routes(host.token(), "HOME")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.taxi.source").value("ESTIMATE"));
		assertThat(taxi.calls()).isEmpty();
	}

	@Test
	void 택시비가_카카오_값인지_추정으로_대체됐는지_센다() throws Exception {
		double kakaoBefore = results("KAKAO");
		double estimateBefore = results("ESTIMATE");

		routes(host.token(), "HOME");
		assertThat(results("KAKAO") - kakaoBefore).isEqualTo(1);

		// 다른 집이라 캐시가 아닌 새 호출이 실패
		taxi.failAlways();
		routes(pangyoHome.token(), "HOME");
		assertThat(results("ESTIMATE") - estimateBefore).isEqualTo(1);

		// 시작 시간이 없으면 처음부터 추정이라 제외
		jdbcTemplate.update("UPDATE rooms SET time_start = NULL WHERE id = ?", room.roomId());
		routes(host.token(), "HOME");
		assertThat(results("ESTIMATE") - estimateBefore).isEqualTo(1);
	}

	private double results(String source) {
		return meterRegistry.get("hoesikday.kakao.results").tag("use", "TAXI_FARE").tag("source", source).counter().count();
	}

	@Test
	void 회사에서_가기에는_택시비가_없다() throws Exception {
		routes(host.token(), "PLACE")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.taxi").isEmpty());
		assertThat(taxi.calls()).isEmpty();
	}

	private Call onlyCall() {
		assertThat(kakao.calls()).hasSize(1);
		return kakao.calls().getFirst();
	}

	private static void assertNear(LatLng actual, double latitude, double longitude) {
		assertThat(actual.latitude()).isCloseTo(latitude, within(NEAR));
		assertThat(actual.longitude()).isCloseTo(longitude, within(NEAR));
	}

	private ResultActions routes(String token, String to) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/routes", room.roomId())
			.param("to", to)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private long addCandidate(AddVenueCandidateRequest request) {
		venueVoteService.addCandidate(host.userId(), room.roomId(), request);
		return jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
	}

	private CreateUserResponse createUser(String name, Long homeStationId, String homeRoadAddress,
		String homeAddressKey) {
		return userService.create(new CreateUserRequest(name, homeStationId, homeRoadAddress, homeAddressKey, null,
			null, null, null, null), "JUnit");
	}

	private static Route route(String type, int seconds, int transfers, Step step) {
		return new Route(new RouteProperties(type, 5000, seconds, transfers, new Fare(1500, null, null)),
			List.of(step));
	}

	private static Step subway(String line, String lineType, int seconds, String board, String alight) {
		return new Step(new StepProperties("SUBWAY", 5000, seconds, null, List.of(new Stop(board), new Stop(alight)),
			List.of(new Vehicle(line, lineType))), new Path(List.of()));
	}

	private static Step bus(String line, String lineType, int seconds, String board, String alight) {
		return new Step(new StepProperties("BUS", 5000, seconds, null, List.of(new Stop(board), new Stop(alight)),
			List.of(new Vehicle(line, lineType))), new Path(List.of()));
	}
}
