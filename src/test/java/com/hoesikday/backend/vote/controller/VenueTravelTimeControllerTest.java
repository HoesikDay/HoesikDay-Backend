package com.hoesikday.backend.vote.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Fare;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Path;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Route;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.RouteProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Stop;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration.FakeKakaoTransitClient;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.transit.service.LastTrainCalculator;
import com.hoesikday.backend.transit.service.SubwayGraph;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.service.VenueVoteService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManagerFactory;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
 * 실제 PostgreSQL 컨테이너로 확인. 회식 회사(테헤란로 152)의 가까운 역은 역삼, 회식은 19시~21시.
 * 지하철: 역삼 ↔ 강남(2호선) 1.5분, 강남 ↔ 교대 2분, 강남(신분당) ↔ 양재 3분, 양재 ↔ 판교 10분, 강남 환승 4분.
 * 막차(평일): 역삼 00:10 → 강남 00:12 → 교대 00:15.
 * 양재 00:06 열차는 강남 00:09 도착 + 환승 4분 = 00:13이라 강남 00:12를 놓쳐, 양재의 막차는 23:30.
 * 막차(휴일): 역삼 22:50 → 강남 → 교대 22:55.
 * 기본값은 가짜 카카오가 늘 실패해 우리 추정을 확인, 카카오 계산은 해당 테스트에서 따로 설정
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class VenueTravelTimeControllerTest {

	@Autowired
	private EntityManagerFactory entityManagerFactory;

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
	private VenueVoteService venueVoteService;

	@Autowired
	private SubwayGraph subwayGraph;

	@Autowired
	private LastTrainCalculator lastTrainCalculator;

	@Autowired
	private FakeKakaoTransitClient kakao;

	private long gyodae;
	private long yangjae;

	/** 방장: 집 = 교대(근처역) */
	private CreateUserResponse host;
	/** 집 = 판교 주소 (가까운 역 판교) */
	private CreateUserResponse pangyoHome;
	/** 집 정보 없음 */
	private CreateUserResponse noHome;
	/** 집 = 양재(근처역)인데 불참 */
	private CreateUserResponse declined;

	private CreateRoomResponse room;
	private long yeoksamCandidate;
	private long yangjaeCandidate;
	private long noStationCandidate;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		kakao.reset();
		kakao.failAlways();
		long yeoksam = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		long gangnam2 = PlaceFixtures.station(jdbcTemplate, "강남", "2호선", 37.4979, 127.0276);
		long gangnamSinbundang = PlaceFixtures.station(jdbcTemplate, "강남", "신분당선", 37.4966, 127.0283);
		gyodae = PlaceFixtures.station(jdbcTemplate, "교대", "2호선", 37.4934, 127.0140);
		yangjae = PlaceFixtures.station(jdbcTemplate, "양재", "신분당선", 37.4846, 127.0342);
		long pangyo = PlaceFixtures.station(jdbcTemplate, "판교", "신분당선", 37.3948, 127.1112);
		both(yeoksam, gangnam2, "1.50", "RIDE");
		both(gangnam2, gyodae, "2.00", "RIDE");
		both(gangnamSinbundang, yangjae, "3.00", "RIDE");
		both(yangjae, pangyo, "10.00", "RIDE");
		both(gangnam2, gangnamSinbundang, "4.00", "TRANSFER");
		subwayGraph.reload();
		connection("WEEKDAY", 0, yeoksam, "00:10", gangnam2, "00:12");
		connection("WEEKDAY", 0, gangnam2, "00:12", gyodae, "00:15");
		connection("WEEKDAY", 1, yangjae, "00:06", gangnamSinbundang, "00:09");
		connection("WEEKDAY", 2, yangjae, "23:30", gangnamSinbundang, "23:33");
		connection("HOLIDAY", 0, yeoksam, "22:50", gangnam2, "22:52");
		connection("HOLIDAY", 0, gangnam2, "22:52", gyodae, "22:55");
		lastTrainCalculator.reload();

		host = createUser("박대리", gyodae, null, null);
		pangyoHome = createUser("김팀장", null, TestAddresses.PANGYO, TestAddresses.PANGYO_KEY);
		noHome = createUser("이과장", null, null, null);
		declined = createUser("최사원", yangjae, null, null);

		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		JoinRoomRequest join = new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null);
		roomService.join(pangyoHome.userId(), room.code(), join);
		roomService.join(noHome.userId(), room.code(), join);
		roomService.join(declined.userId(), room.code(), join);
		roomService.updateMyMembership(declined.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, false));

		long yeoksamGrill = PlaceFixtures.restaurant(jdbcTemplate, "역삼 숯불갈비", "MEAT", null, 37.5003, 127.0368);
		// 2km 안에 역이 없는 가게 (제주)
		long jejuRestaurant = PlaceFixtures.restaurant(jdbcTemplate, "제주 흑돼지", "MEAT", null, 33.4996, 126.5312);
		yeoksamCandidate = addCandidate(new AddVenueCandidateRequest(yeoksamGrill, null, null, null, null, null));
		yangjaeCandidate = addCandidate(new AddVenueCandidateRequest(null, "양재 곱창", yangjae,
			RestaurantCategory.MEAT, null, null));
		noStationCandidate = addCandidate(new AddVenueCandidateRequest(jejuRestaurant, null, null, null, null, null));
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		kakao.reset();
		jdbcTemplate.update("DELETE FROM holidays WHERE name = '테스트 공휴일'");
		subwayGraph.reload();
		lastTrainCalculator.reload();
	}

	@Test
	void 후보마다_회사에서_내_귀가_귀가_평균_최장을_준다() throws Exception {
		travelTimes(host.token())
			.andExpect(status().isOk())
			// 카카오로 계산하지 못하면 우리 추정
			.andExpect(jsonPath("$.data.source").value("ESTIMATE"))
			.andExpect(jsonPath("$.data.candidates.length()").value(3))
			// 역삼: 회사(역삼)에서 0분. 귀가는 방장(교대) 3.5분, 판교 주소 1.5 + 환승 4 + 3 + 10 = 18.5분
			.andExpect(jsonPath("$.data.candidates[0].candidateId").value(yeoksamCandidate))
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(0))
			.andExpect(jsonPath("$.data.candidates[0].myCommuteMinutes").value(4))
			.andExpect(jsonPath("$.data.candidates[0].averageCommuteMinutes").value(11))
			.andExpect(jsonPath("$.data.candidates[0].longestCommuteMinutes").value(19))
			// 집 정보가 없는 이과장, 불참한 최사원은 평균·최장에서 제외
			.andExpect(jsonPath("$.data.candidates[0].commuteMemberCount").value(2))
			// 양재: 회사에서 1.5 + 환승 4 + 3 = 8.5분. 귀가는 방장 3 + 4 + 2 = 9분, 판교 10분
			.andExpect(jsonPath("$.data.candidates[1].candidateId").value(yangjaeCandidate))
			.andExpect(jsonPath("$.data.candidates[1].fromOfficeMinutes").value(9))
			.andExpect(jsonPath("$.data.candidates[1].myCommuteMinutes").value(9))
			.andExpect(jsonPath("$.data.candidates[1].averageCommuteMinutes").value(10))
			.andExpect(jsonPath("$.data.candidates[1].longestCommuteMinutes").value(10))
			.andExpect(jsonPath("$.data.candidates[1].commuteMemberCount").value(2))
			// 가까운 역이 없는 가게는 모두 null
			.andExpect(jsonPath("$.data.candidates[2].candidateId").value(noStationCandidate))
			.andExpect(jsonPath("$.data.candidates[2].fromOfficeMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[2].myCommuteMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[2].averageCommuteMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[2].longestCommuteMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[2].commuteMemberCount").value(0));
	}

	@Test
	void 내_귀가는_보는_사람마다_다르고_다른_멤버의_개별_시간은_주지_않는다() throws Exception {
		travelTimes(pangyoHome.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates[0].myCommuteMinutes").value(19))
			.andExpect(jsonPath("$.data.candidates[1].myCommuteMinutes").value(10))
			// 평균·최장은 누가 봐도 동일
			.andExpect(jsonPath("$.data.candidates[0].averageCommuteMinutes").value(11))
			.andExpect(jsonPath("$.data.candidates[0].members").doesNotExist());

		// 집 정보가 없으면 내 귀가만 null
		travelTimes(noHome.token())
			.andExpect(jsonPath("$.data.candidates[0].myCommuteMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(0));

		// 불참 중이어도 내 귀가는 표시 (평균에서는 제외)
		travelTimes(declined.token())
			.andExpect(jsonPath("$.data.candidates[1].myCommuteMinutes").value(0))
			.andExpect(jsonPath("$.data.candidates[1].commuteMemberCount").value(2));
	}

	@Test
	void 회사에서_시간은_내가_이_회식에서_고른_출발_회사_기준이다() throws Exception {
		// 김팀장이 이 회식의 출발 회사를 판교로 변경 (회식 회사는 강남 유지)
		roomService.updateMyMembership(pangyoHome.userId(), room.roomId(),
			new UpdateMyMembershipRequest(TestAddresses.PANGYO, TestAddresses.PANGYO_KEY, null, null));

		// 판교 → 역삼: 10 + 3 + 환승 4 + 1.5 = 18.5분, 판교 → 양재: 10분
		travelTimes(pangyoHome.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(19))
			.andExpect(jsonPath("$.data.candidates[1].fromOfficeMinutes").value(10))
			// 귀가 평균·최장은 출발 회사와 무관
			.andExpect(jsonPath("$.data.candidates[0].averageCommuteMinutes").value(11));

		// 다른 멤버는 자기 출발 회사(강남, 가까운 역 역삼) 기준 유지
		travelTimes(host.token())
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(0))
			.andExpect(jsonPath("$.data.candidates[1].fromOfficeMinutes").value(9));

		// 내 회사 좌표가 없으면(예전 데이터) 회식 회사(역삼) 기준
		jdbcTemplate.update("UPDATE room_members SET office_location = NULL WHERE room_id = ? AND user_id = ?",
			room.roomId(), pangyoHome.userId());
		travelTimes(pangyoHome.token())
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(0))
			.andExpect(jsonPath("$.data.candidates[1].fromOfficeMinutes").value(9));
	}

	@Test
	void 내_막차를_후보마다_주고_택시비는_주지_않는다() throws Exception {
		travelTimes(host.token())
			.andExpect(status().isOk())
			// 자정을 넘긴 막차
			.andExpect(jsonPath("$.data.candidates[0].myLastTrain").value("00:10"))
			// 양재역의 마지막 열차(00:06)가 아니라 강남에서 갈아탈 열차까지 이어지는 23:30
			.andExpect(jsonPath("$.data.candidates[1].myLastTrain").value("23:30"))
			.andExpect(jsonPath("$.data.candidates[2].myLastTrain").isEmpty())
			// 택시비는 확정 탭 가는 길에서만 응답
			.andExpect(jsonPath("$.data.candidates[0].myTaxiFare").doesNotExist());

		// 판교 집: 시각표로 이어지지 않아 막차 없음
		travelTimes(pangyoHome.token())
			.andExpect(jsonPath("$.data.candidates[0].myLastTrain").isEmpty());
		// 집 정보가 없으면 null
		travelTimes(noHome.token())
			.andExpect(jsonPath("$.data.candidates[0].myLastTrain").isEmpty());
		// 장소와 집이 같은 역이면 막차 없음
		travelTimes(declined.token())
			.andExpect(jsonPath("$.data.candidates[1].myLastTrain").isEmpty());
	}

	@Test
	void 확정_날짜가_토요일_일요일_공휴일이면_휴일_시각표로_막차를_계산한다() throws Exception {
		LocalDate today = LocalDate.now();
		confirmDate(today.with(TemporalAdjusters.next(DayOfWeek.SUNDAY)));
		travelTimes(host.token()).andExpect(jsonPath("$.data.candidates[0].myLastTrain").value("22:50"));

		LocalDate wednesday = today.with(TemporalAdjusters.next(DayOfWeek.WEDNESDAY));
		jdbcTemplate.update("DELETE FROM holidays WHERE date = ?", wednesday);
		jdbcTemplate.update("INSERT INTO holidays (date, name) VALUES (?, '테스트 공휴일')", wednesday);
		confirmDate(wednesday);
		travelTimes(host.token()).andExpect(jsonPath("$.data.candidates[0].myLastTrain").value("22:50"));

		LocalDate thursday = today.with(TemporalAdjusters.next(DayOfWeek.THURSDAY));
		jdbcTemplate.update("DELETE FROM holidays WHERE date = ?", thursday);
		confirmDate(thursday);
		travelTimes(host.token()).andExpect(jsonPath("$.data.candidates[0].myLastTrain").value("00:10"));
	}

	@Test
	void 불참을_취소하면_평균과_최장에_다시_들어간다() throws Exception {
		roomService.updateMyMembership(declined.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, true));

		// 역삼 → 양재(최사원 집): 1.5 + 환승 4 + 3 = 8.5분 → 평균 (3.5 + 18.5 + 8.5) / 3 = 10.17
		travelTimes(host.token())
			.andExpect(jsonPath("$.data.candidates[0].commuteMemberCount").value(3))
			.andExpect(jsonPath("$.data.candidates[0].averageCommuteMinutes").value(10));
	}

	@Test
	void 확정_전이면_카카오_가장_빠른_경로로_계산하고_막차는_우리_시각표다() throws Exception {
		kakao.reset();
		respondFromKakao();

		travelTimes(host.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.source").value("KAKAO"))
			// 역삼 숯불갈비: 회사에서 20분, 내 집(교대) 30분, 판교 50분
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(20))
			.andExpect(jsonPath("$.data.candidates[0].myCommuteMinutes").value(30))
			.andExpect(jsonPath("$.data.candidates[0].averageCommuteMinutes").value(40))
			.andExpect(jsonPath("$.data.candidates[0].longestCommuteMinutes").value(50))
			// 집 정보가 없는 이과장, 불참한 최사원은 제외
			.andExpect(jsonPath("$.data.candidates[0].commuteMemberCount").value(2))
			// 막차는 카카오와 무관하게 동일
			.andExpect(jsonPath("$.data.candidates[0].myLastTrain").value("00:10"))
			// 제주 가게: 대중교통 경로가 없고 멀어서 null
			.andExpect(jsonPath("$.data.candidates[2].fromOfficeMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[2].averageCommuteMinutes").isEmpty())
			.andExpect(jsonPath("$.data.candidates[2].commuteMemberCount").value(0));

		// 후보 3곳 × (회사 → 장소, 장소 → 방장 집, 장소 → 판교 집). 내 귀가는 방장 귀가와 같은 경로라 한 번만 호출
		assertThat(kakao.calls()).hasSize(9);
	}

	@Test
	void 카카오로_하나라도_못_받으면_모든_후보를_우리_추정으로_보여준다() throws Exception {
		kakao.reset();
		respondFromKakao();
		kakao.failNext();

		travelTimes(host.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.source").value("ESTIMATE"))
			.andExpect(jsonPath("$.data.candidates[0].fromOfficeMinutes").value(0))
			.andExpect(jsonPath("$.data.candidates[0].myCommuteMinutes").value(4));
	}

	@Test
	void 확정된_회식은_카카오를_부르지_않고_우리_추정이다() throws Exception {
		kakao.reset();
		respondFromKakao();
		confirmDate(LocalDate.now().plusDays(7));

		travelTimes(host.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.source").value("ESTIMATE"))
			.andExpect(jsonPath("$.data.candidates[0].myCommuteMinutes").value(4));

		assertThat(kakao.calls()).isEmpty();
	}

	@Test
	void 카카오_값인지_추정으로_대체됐는지_센다() throws Exception {
		double kakaoBefore = results("KAKAO");
		double estimateBefore = results("ESTIMATE");
		kakao.reset();
		respondFromKakao();

		travelTimes(host.token());
		assertThat(results("KAKAO") - kakaoBefore).isEqualTo(1);

		kakao.failNext();
		travelTimes(host.token());
		assertThat(results("ESTIMATE") - estimateBefore).isEqualTo(1);

		// 확정된 회식은 처음부터 추정이라 제외
		confirmDate(LocalDate.now().plusDays(7));
		travelTimes(host.token());
		assertThat(results("ESTIMATE") - estimateBefore).isEqualTo(1);
	}

	@Test
	void 참석자가_늘어도_쿼리_수는_그대로다() throws Exception {
		// 첫 요청은 기기 토큰의 마지막 사용 일시도 저장하므로 비교에서 제외
		queriesForTravelTimes();
		long before = queriesForTravelTimes();

		for (long station : List.of(gyodae, yangjae, PlaceFixtures.station(jdbcTemplate, "잠실", "2호선", 37.5133, 127.1001))) {
			CreateUserResponse user = createUser("참석자", station, null, null);
			roomService.join(user.userId(), room.code(),
				new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null));
		}

		assertThat(queriesForTravelTimes()).isEqualTo(before);
	}

	private long queriesForTravelTimes() throws Exception {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		try {
			mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates/travel-times", room.roomId())
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
				.andExpect(status().isOk());
			return statistics.getPrepareStatementCount();
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private double results(String source) {
		return meterRegistry.get("hoesikday.kakao.results").tag("use", "TRAVEL_TIME").tag("source", source).counter().count();
	}

	@Test
	void 후보가_없으면_빈_목록이고_참여하지_않은_회식은_404다() throws Exception {
		jdbcTemplate.update("UPDATE venue_candidates SET deleted_at = now()");
		travelTimes(host.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.candidates.length()").value(0));

		CreateUserResponse stranger = createUser("외부인", null, null, null);
		travelTimes(stranger.token())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
	}

	/** 가짜 카카오: 제주 가게는 경로 없음, 방장 집(교대역)까지 30분, 회사 → 장소 20분, 나머지(장소 → 판교 집) 50분 */
	private void respondFromKakao() {
		LatLng gyodaeStation = new LatLng(37.4934, 127.0140);
		List<LatLng> venues = List.of(new LatLng(37.5003, 127.0368), new LatLng(37.4846, 127.0342));
		kakao.respondWith(call -> {
			if (call.from().latitude() < 34 || call.to().latitude() < 34) {
				return List.of();
			}
			if (call.to().equals(gyodaeStation)) {
				return List.of(subway(30));
			}
			return List.of(subway(venues.contains(call.to()) ? 20 : 50));
		});
	}

	private static Route subway(int minutes) {
		int seconds = minutes * 60;
		return new Route(new RouteProperties("SUBWAY", 5000, seconds, 0, new Fare(1500, null, null)),
			List.of(new Step(new StepProperties("SUBWAY", 5000, seconds, null, List.of(new Stop("역삼"), new Stop("교대")),
				List.of(new Vehicle("2호선", "일반"))), new Path(List.of()))));
	}

	/** 확정 날짜만 변경 (막차 요일 구분 확인용) */
	private void confirmDate(LocalDate date) {
		Long hostMemberId = jdbcTemplate.queryForObject(
			"SELECT id FROM room_members WHERE room_id = ? AND user_id = ?", Long.class, room.roomId(), host.userId());
		jdbcTemplate.update("INSERT INTO date_options (room_id, added_by, date, created_at) VALUES (?, ?, ?, now())",
			room.roomId(), hostMemberId, date);
		jdbcTemplate.update("UPDATE rooms SET confirmed_date_option_id = (SELECT max(id) FROM date_options) WHERE id = ?",
			room.roomId());
	}

	private void connection(String dayType, int trip, long from, String departure, long to, String arrival) {
		jdbcTemplate.update("INSERT INTO train_connections (day_type, trip, from_station_id, departure_seconds, "
				+ "to_station_id, arrival_seconds) VALUES (?, ?, ?, ?, ?, ?)", dayType, trip, from,
			serviceSeconds(departure), to, serviceSeconds(arrival));
	}

	/** "HH:mm" → 운행일 기준 초 (03시 전은 다음 날) */
	private static int serviceSeconds(String clock) {
		String[] parts = clock.split(":");
		int seconds = Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60;
		return seconds < 3 * 3600 ? seconds + 24 * 3600 : seconds;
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

	private void both(long a, long b, String minutes, String kind) {
		jdbcTemplate.update("INSERT INTO subway_edges (from_station_id, to_station_id, kind, minutes) "
			+ "VALUES (?, ?, ?, ?::numeric)", a, b, kind, minutes);
		jdbcTemplate.update("INSERT INTO subway_edges (from_station_id, to_station_id, kind, minutes) "
			+ "VALUES (?, ?, ?, ?::numeric)", b, a, kind, minutes);
	}

	private ResultActions travelTimes(String token) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/venue-candidates/travel-times", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
