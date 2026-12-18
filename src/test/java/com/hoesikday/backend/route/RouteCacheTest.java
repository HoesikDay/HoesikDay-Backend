package com.hoesikday.backend.route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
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
import com.hoesikday.backend.support.FakeKakaoTaxiFareConfiguration.FakeKakaoTaxiFareClient;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration.FakeKakaoTransitClient;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.service.DateVoteService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 가는 길 캐시. 다른 테스트는 캐시를 끄고 돌므로(application-default.yaml) 여기서만 운영과 같은 Caffeine으로 켠다.
 * 캐시는 테스트끼리 공유되므로 매번 비운다.
 */
@SpringBootTest(properties = "spring.cache.type=caffeine")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RouteCacheTest {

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

	@Autowired
	private CacheManager cacheManager;

	/** 집 = 교대(근처역) */
	private CreateUserResponse host;
	/** 집 = 양재(근처역), 회사는 방장과 같은 회식 회사 */
	private CreateUserResponse member;
	private CreateRoomResponse room;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		cacheManager.getCache(CacheConfig.TRANSIT_ROUTE).clear();
		cacheManager.getCache(CacheConfig.TAXI_FARE).clear();
		kakao.reset();
		taxi.reset();
		kakao.respondWith(List.of(new Route(new RouteProperties("SUBWAY", 5000, 600, 0, new Fare(1500, null, null)),
			List.of(new Step(new StepProperties("SUBWAY", 5000, 600, null, List.of(new Stop("역삼"), new Stop("강남")),
				List.of(new Vehicle("2호선", "일반"))), new Path(List.of()))))));

		long gyodae = PlaceFixtures.station(jdbcTemplate, "교대", "2호선", 37.4934, 127.0140);
		long yangjae = PlaceFixtures.station(jdbcTemplate, "양재", "신분당선", 37.4846, 127.0342);
		host = createUser("박대리", gyodae);
		member = createUser("김팀장", yangjae);
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(member.userId(), room.code(),
			new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null));

		long grill = PlaceFixtures.restaurant(jdbcTemplate, "역삼 숯불갈비", "MEAT", null, 37.5003, 127.0368);
		venueVoteService.addCandidate(host.userId(), room.roomId(),
			new AddVenueCandidateRequest(grill, null, null, null, null, null));
		long candidate = jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
		long dateOption = dateVoteService.addDateOption(host.userId(), room.roomId(), LocalDate.now().plusDays(7))
			.options().getFirst().dateOptionId();
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOption, candidate);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		kakao.reset();
		taxi.reset();
	}

	@Test
	void 같은_사람이_다시_열면_카카오를_다시_부르지_않고_같은_경로를_준다() throws Exception {
		routes(host.token(), "PLACE").andExpect(status().isOk());
		routes(host.token(), "PLACE")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.routes[0].minutes").value(10))
			.andExpect(jsonPath("$.data.routes[0].legs[0].lineName").value("2호선"))
			.andExpect(jsonPath("$.data.mapUrl").exists());

		assertThat(kakao.calls()).hasSize(1);
	}

	@Test
	void 같은_회사에서_같은_장소로_가는_다른_멤버도_한_번만_부른다() throws Exception {
		routes(host.token(), "PLACE").andExpect(status().isOk());
		routes(member.token(), "PLACE").andExpect(status().isOk());

		assertThat(kakao.calls()).hasSize(1);
	}

	@Test
	void 집이_다르면_따로_부른다() throws Exception {
		routes(host.token(), "HOME").andExpect(status().isOk());
		routes(member.token(), "HOME").andExpect(status().isOk());
		routes(host.token(), "HOME").andExpect(status().isOk());

		assertThat(kakao.calls()).hasSize(2);
	}

	@Test
	void 택시비는_같은_장소_집_출발_시각이면_하루_동안_다시_부르지_않는다() throws Exception {
		routes(host.token(), "HOME").andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));
		routes(host.token(), "HOME").andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));
		routes(member.token(), "HOME").andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));

		// 방장 집 1번, 김팀장 집 1번
		assertThat(taxi.calls()).hasSize(2);
	}

	@Test
	void 회식이_끝난_뒤에는_끝나기_전에_받아_둔_택시비를_쓴다() throws Exception {
		// 오늘 0시 시작 2시간 → 2시에 끝남. 카카오는 지난 출발 시각을 받지 않아 새로 부를 수 없다
		assumeTrue(LocalTime.now(TimeConfig.KOREA).isAfter(LocalTime.of(2, 1)), "새벽 2시 전에는 아직 안 끝났다");
		LocalDate today = LocalDate.now(TimeConfig.KOREA);
		jdbcTemplate.update("UPDATE date_options SET date = ? WHERE id = "
			+ "(SELECT confirmed_date_option_id FROM rooms WHERE id = ?)", today, room.roomId());
		jdbcTemplate.update("UPDATE rooms SET time_start = '00:00' WHERE id = ?", room.roomId());

		// 받아 둔 요금이 없으면 추정
		routes(host.token(), "HOME").andExpect(jsonPath("$.data.taxi.source").value("ESTIMATE"));

		// 끝나기 전에 받아 둔 요금(역삼 숯불갈비 → 교대, 오늘 02:00 출발)이 있으면 그것을 쓴다
		cacheManager.getCache(CacheConfig.TAXI_FARE).put(
			"37.50030,127.03680>37.49340,127.01400@" + today.format(DateTimeFormatter.BASIC_ISO_DATE) + "0200", 20_000);
		routes(host.token(), "HOME")
			// 02시 출발이라 20% 할증: 20,000 × 1.2 = 24,000
			.andExpect(jsonPath("$.data.taxi.fare").value(24_000))
			.andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));
		assertThat(taxi.calls()).isEmpty();
	}

	@Test
	void 택시비_실패는_캐시에_남기지_않고_다음에_다시_부른다() throws Exception {
		taxi.failAlways();
		routes(host.token(), "HOME").andExpect(jsonPath("$.data.taxi.source").value("ESTIMATE"));

		taxi.reset();
		routes(host.token(), "HOME").andExpect(jsonPath("$.data.taxi.source").value("KAKAO"));
		assertThat(taxi.calls()).hasSize(1);
	}

	@Test
	void 카카오_장애는_캐시에_남기지_않고_다음_요청에서_다시_부른다() throws Exception {
		kakao.failNext();

		routes(host.token(), "PLACE")
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("ROUTE_503"));
		routes(host.token(), "PLACE").andExpect(status().isOk());

		assertThat(kakao.calls()).hasSize(2);
	}

	@Test
	void 경로가_없다는_결과도_캐시한다() throws Exception {
		kakao.respondWith(List.of());

		routes(host.token(), "PLACE").andExpect(jsonPath("$.data.routes.length()").value(0));
		routes(host.token(), "PLACE").andExpect(jsonPath("$.data.routes.length()").value(0));

		assertThat(kakao.calls()).hasSize(1);
	}

	@Test
	void 확정_전_장소_탭에서_받은_경로를_확정_후_가는_길이_다시_쓴다() throws Exception {
		roomConfirmationService.cancel(host.userId(), room.roomId());
		mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates/travel-times", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.source").value("KAKAO"));
		int afterTravelTimes = kakao.calls().size();

		long candidate = jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
		long dateOption = jdbcTemplate.queryForObject("SELECT max(id) FROM date_options", Long.class);
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOption, candidate);
		routes(host.token(), "PLACE").andExpect(status().isOk());
		routes(host.token(), "HOME").andExpect(status().isOk());

		// 회사 → 장소, 장소 → 방장 집, 장소 → 김팀장 집
		assertThat(afterTravelTimes).isEqualTo(3);
		assertThat(kakao.calls()).hasSize(afterTravelTimes);
	}

	@Test
	void 장소_탭을_다시_열면_카카오를_다시_부르지_않는다() throws Exception {
		roomConfirmationService.cancel(host.userId(), room.roomId());

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates/travel-times", room.roomId())
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + member.token()))
				.andExpect(jsonPath("$.data.source").value("KAKAO"))
				.andExpect(jsonPath("$.data.candidates[0].averageCommuteMinutes").value(10));
		}

		assertThat(kakao.calls()).hasSize(3);
	}

	private ResultActions routes(String token, String to) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/routes", room.roomId())
			.param("to", to)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private CreateUserResponse createUser(String name, Long homeStationId) {
		return userService.create(new CreateUserRequest(name, homeStationId, null, null, null, null, null, null, null),
			"JUnit");
	}
}
