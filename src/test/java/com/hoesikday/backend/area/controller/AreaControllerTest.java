package com.hoesikday.backend.area.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.area.service.AreaStations;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomConfirmationService;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.QueryCounter;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.transit.service.SubwayGraph;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.service.DateVoteService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDate;
import java.time.LocalTime;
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
 * 추천 동네와 동네 음식점 목록 API를 실제 PostgreSQL 컨테이너로 확인.
 * 지하철: 역삼 ↔ 강남(2호선) 1.5분, 강남 ↔ 교대 2분, 교대 ↔ 사당 1분, 강남(신분당) ↔ 양재 3분, 양재 ↔ 판교 10분,
 * 판교 ↔ 광교 15분, 강남 환승 4분. 회식 회사(테헤란로 152)의 가까운 역은 역삼.
 * 가게: 사당만 99곳, 나머지 역은 100곳씩. 역삼 ↔ 강남은 약 830m라 서로의 1km 안.
 * 참석자 집: 방장 = 교대(근처역), 김팀장 = 판교 주소. 이과장은 집 정보 없음, 최사원(양재)은 불참
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AreaControllerTest {

	@Autowired
	private EntityManagerFactory entityManagerFactory;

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
	private DateVoteService dateVoteService;

	@Autowired
	private RoomConfirmationService roomConfirmationService;

	@Autowired
	private SubwayGraph subwayGraph;

	@Autowired
	private AreaStations areaStations;

	private long yeoksam;
	private long gangnam2;
	private long gangnamSinbundang;
	private long gyodae;
	private long yangjae;
	private long pangyo;
	private long gwanggyo;

	private CreateUserResponse host;
	private CreateUserResponse pangyoHome;
	private CreateUserResponse noHome;
	private CreateRoomResponse room;
	private long gangnamGrill;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		yeoksam = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		gangnam2 = PlaceFixtures.station(jdbcTemplate, "강남", "2호선", 37.4979, 127.0276);
		gangnamSinbundang = PlaceFixtures.station(jdbcTemplate, "강남", "신분당선", 37.4966, 127.0283);
		gyodae = PlaceFixtures.station(jdbcTemplate, "교대", "2호선", 37.4934, 127.0140);
		long sadang = PlaceFixtures.station(jdbcTemplate, "사당", "2호선", 37.4766, 126.9816);
		yangjae = PlaceFixtures.station(jdbcTemplate, "양재", "신분당선", 37.4846, 127.0342);
		pangyo = PlaceFixtures.station(jdbcTemplate, "판교", "신분당선", 37.3948, 127.1112);
		gwanggyo = PlaceFixtures.station(jdbcTemplate, "광교", "신분당선", 37.2997, 127.0443);
		both(yeoksam, gangnam2, "1.50", "RIDE");
		both(gangnam2, gyodae, "2.00", "RIDE");
		both(gyodae, sadang, "1.00", "RIDE");
		both(gangnamSinbundang, yangjae, "3.00", "RIDE");
		both(yangjae, pangyo, "10.00", "RIDE");
		both(pangyo, gwanggyo, "15.00", "RIDE");
		both(gangnam2, gangnamSinbundang, "4.00", "TRANSFER");
		subwayGraph.reload();

		restaurants("역삼", 100, 37.5006, 127.0364);
		restaurants("강남", 100, 37.4979, 127.0276);
		restaurants("교대", 100, 37.4934, 127.0140);
		restaurants("사당", 99, 37.4766, 126.9816);
		restaurants("양재", 100, 37.4846, 127.0342);
		restaurants("판교", 100, 37.3948, 127.1112);
		restaurants("광교", 100, 37.2997, 127.0443);
		// 강남 2호선 역에서 북쪽으로 약 67m
		gangnamGrill = PlaceFixtures.restaurant(jdbcTemplate, "강남 숯불갈비", "MEAT", null, 37.4985, 127.0276);
		// 강남 역 묶음에서 1.4km 넘게 떨어진 가게, 폐업한 가게
		PlaceFixtures.restaurant(jdbcTemplate, "강남 먼 고깃집", "MEAT", null, 37.5114, 127.0276);
		PlaceFixtures.close(jdbcTemplate,
			PlaceFixtures.restaurant(jdbcTemplate, "강남 폐업 고깃집", "MEAT", null, 37.4980, 127.0276));
		areaStations.reload();

		host = createUser("박대리", gyodae, null, null);
		pangyoHome = createUser("김팀장", null, TestAddresses.PANGYO, TestAddresses.PANGYO_KEY);
		noHome = createUser("이과장", null, null, null);
		CreateUserResponse declined = createUser("최사원", yangjae, null, null);

		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		join(pangyoHome);
		join(noHome);
		join(declined);
		roomService.updateMyMembership(declined.userId(), room.roomId(),
			new UpdateMyMembershipRequest(null, null, null, false));
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		subwayGraph.reload();
		areaStations.reload();
	}

	@Test
	void 참석자가_늘어도_쿼리_수는_그대로다() throws Exception {
		// 첫 요청은 기기 토큰의 마지막 사용 일시도 저장하므로 비교에서 제외
		areas(host.token());
		long before = QueryCounter.count(entityManagerFactory, () -> areas(host.token()));

		join(createUser("역", yangjae, null, null));
		join(createUser("주소 1", null, TestAddresses.JEONGJA, TestAddresses.JEONGJA_KEY));
		join(createUser("주소 2", null, TestAddresses.YEOKSAM, TestAddresses.YEOKSAM_KEY));

		assertThat(QueryCounter.count(entityManagerFactory, () -> areas(host.token()))).isEqualTo(before);
	}

	@Test
	void 귀가_평균이_짧은_역부터_최대_5곳을_추천한다() throws Exception {
		// 귀가(교대 집, 판교 집): 강남 2·13, 양재 9·10, 교대 0·19, 판교 19·0, 역삼 3.5·18.5
		areas(host.token())
			.andExpect(status().isOk())
			// 집 정보가 없는 이과장, 불참한 최사원은 제외
			.andExpect(jsonPath("$.data.commuteMemberCount").value(2))
			.andExpect(jsonPath("$.data.areas.length()").value(5))
			// 강남: 평균 7.5분, 역 묶음은 대표 역(2호선) 하나로 표시
			.andExpect(jsonPath("$.data.areas[0].stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.areas[0].name").value("강남"))
			.andExpect(jsonPath("$.data.areas[0].fromOfficeMinutes").value(2))
			.andExpect(jsonPath("$.data.areas[0].averageCommuteMinutes").value(8))
			.andExpect(jsonPath("$.data.areas[0].longestCommuteMinutes").value(13))
			// 평균 9.5분이 셋이면 최장이 짧은 양재(10분)가 먼저
			.andExpect(jsonPath("$.data.areas[1].stationId").value(yangjae))
			.andExpect(jsonPath("$.data.areas[1].fromOfficeMinutes").value(9))
			.andExpect(jsonPath("$.data.areas[1].averageCommuteMinutes").value(10))
			.andExpect(jsonPath("$.data.areas[1].longestCommuteMinutes").value(10))
			// 평균·최장이 같으면 회사에서 가까운 교대(3.5분)가 판교(18.5분)보다 먼저
			.andExpect(jsonPath("$.data.areas[2].stationId").value(gyodae))
			.andExpect(jsonPath("$.data.areas[2].fromOfficeMinutes").value(4))
			.andExpect(jsonPath("$.data.areas[3].stationId").value(pangyo))
			.andExpect(jsonPath("$.data.areas[3].fromOfficeMinutes").value(19))
			// 사당(평균 10.5분)은 가게가 99곳이라 제외, 평균 11분인 역삼이 5번째
			.andExpect(jsonPath("$.data.areas[4].stationId").value(yeoksam))
			.andExpect(jsonPath("$.data.areas[4].fromOfficeMinutes").value(0))
			.andExpect(jsonPath("$.data.areas[4].averageCommuteMinutes").value(11))
			// 다른 멤버의 개별 시간은 미포함
			.andExpect(jsonPath("$.data.areas[0].members").doesNotExist());

		// 모든 멤버에게 같은 결과
		areas(noHome.token())
			.andExpect(jsonPath("$.data.areas[0].stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.areas[4].stationId").value(yeoksam));
	}

	@Test
	void 회사에서_30분이_넘는_역은_추천하지_않는다() throws Exception {
		// 광교 집 멤버가 들어오면 광교(평균 16.3분)가 4번째지만, 회사에서 33.5분이라 제외
		join(createUser("정주임", gwanggyo, null, null));
		areas(host.token())
			.andExpect(jsonPath("$.data.commuteMemberCount").value(3))
			.andExpect(jsonPath("$.data.areas[0].stationId").value(pangyo))
			.andExpect(jsonPath("$.data.areas[1].stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.areas[2].stationId").value(yangjae))
			.andExpect(jsonPath("$.data.areas[3].stationId").value(gyodae))
			.andExpect(jsonPath("$.data.areas[4].stationId").value(yeoksam));

		// 회사 좌표가 없는 예전 회식은 회사 조건 없이 고르고 회사에서 시간은 null (멤버 회사 좌표도 없는 예전 데이터)
		jdbcTemplate.update("UPDATE rooms SET office_location = NULL WHERE id = ?", room.roomId());
		jdbcTemplate.update("UPDATE room_members SET office_location = NULL WHERE room_id = ?", room.roomId());
		areas(host.token())
			.andExpect(jsonPath("$.data.areas[3].stationId").value(gwanggyo))
			.andExpect(jsonPath("$.data.areas[3].fromOfficeMinutes").isEmpty())
			.andExpect(jsonPath("$.data.areas[3].averageCommuteMinutes").value(16));
	}

	@Test
	void 회사에서_시간만_내_출발_회사_기준이고_고르는_조건과_순서는_회식_회사_기준이다() throws Exception {
		// 김팀장이 이 회식의 출발 회사를 판교로 변경 (회식 회사는 강남 그대로)
		roomService.updateMyMembership(pangyoHome.userId(), room.roomId(),
			new UpdateMyMembershipRequest(TestAddresses.PANGYO, TestAddresses.PANGYO_KEY, null, null));
		// 판교에서 광교는 15분이지만 회식 회사(역삼)에서 33.5분이라 김팀장에게도 제외
		join(createUser("정주임", gwanggyo, null, null));

		// 목록·순서는 방장과 같고, 회사에서 시간만 판교 기준
		// 판교 → 판교 0, 양재 10, 교대 10 + 3 + 환승 4 + 2 = 19, 역삼 10 + 3 + 4 + 1.5 = 18.5분
		areas(pangyoHome.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.areas.length()").value(5))
			.andExpect(jsonPath("$.data.areas[0].stationId").value(pangyo))
			.andExpect(jsonPath("$.data.areas[0].fromOfficeMinutes").value(0))
			.andExpect(jsonPath("$.data.areas[1].stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.areas[2].stationId").value(yangjae))
			.andExpect(jsonPath("$.data.areas[2].fromOfficeMinutes").value(10))
			.andExpect(jsonPath("$.data.areas[3].stationId").value(gyodae))
			.andExpect(jsonPath("$.data.areas[3].fromOfficeMinutes").value(19))
			.andExpect(jsonPath("$.data.areas[4].stationId").value(yeoksam))
			.andExpect(jsonPath("$.data.areas[4].fromOfficeMinutes").value(19));

		// 방장은 강남(역삼) 기준 그대로
		areas(host.token())
			.andExpect(jsonPath("$.data.areas[0].stationId").value(pangyo))
			.andExpect(jsonPath("$.data.areas[0].fromOfficeMinutes").value(19))
			.andExpect(jsonPath("$.data.areas[2].fromOfficeMinutes").value(9));

		// 예전 데이터라 내 회사 좌표가 없으면 회식 회사(역삼) 기준
		jdbcTemplate.update("UPDATE room_members SET office_location = NULL WHERE room_id = ? AND user_id = ?",
			room.roomId(), pangyoHome.userId());
		areas(pangyoHome.token())
			.andExpect(jsonPath("$.data.areas[0].fromOfficeMinutes").value(19))
			.andExpect(jsonPath("$.data.areas[2].fromOfficeMinutes").value(9));
	}

	@Test
	void 집_정보가_있는_참석자가_없으면_빈_목록이고_참여하지_않은_회식은_404다() throws Exception {
		CreateRoomResponse lonely = roomService.create(noHome.userId(), new CreateRoomRequest(RoomType.FLASH, "번개",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		mockMvc.perform(get("/api/rooms/{roomId}/areas", lonely.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + noHome.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.commuteMemberCount").value(0))
			.andExpect(jsonPath("$.data.areas.length()").value(0));

		CreateUserResponse stranger = createUser("외부인", null, null, null);
		areas(stranger.token())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		areaRestaurants(stranger.token(), gangnam2, "")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
	}

	@Test
	void 동네_음식점은_역_묶음에서_1km_안의_가게를_가까운_순으로_준다() throws Exception {
		// 강남 100곳 + 숯불갈비 + 역삼 100곳(약 830m) = 201곳, 1km 밖 가게·폐업 가게는 제외
		areaRestaurants(host.token(), gangnam2, "")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.station.stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.station.name").value("강남"))
			.andExpect(jsonPath("$.data.page").value(1))
			.andExpect(jsonPath("$.data.hasNext").value(true))
			.andExpect(jsonPath("$.data.restaurants.length()").value(20))
			.andExpect(jsonPath("$.data.restaurants[0].name").value("강남 가게 001"))
			.andExpect(jsonPath("$.data.restaurants[0].distanceMeters").value(0))
			.andExpect(jsonPath("$.data.restaurants[0].nearestStation.stationId").value(gangnam2));

		// 역 자리의 100곳 다음이 67m 떨어진 숯불갈비
		areaRestaurants(host.token(), gangnam2, "&page=6")
			.andExpect(jsonPath("$.data.restaurants[0].name").value("강남 숯불갈비"))
			.andExpect(jsonPath("$.data.restaurants[0].distanceMeters").value(lessThan(100)));

		// 마지막 가게는 역삼 쪽이라 가까운 역이 역삼
		areaRestaurants(host.token(), gangnam2, "&page=11")
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.restaurants.length()").value(1))
			.andExpect(jsonPath("$.data.restaurants[0].name").value("역삼 가게 100"))
			.andExpect(jsonPath("$.data.restaurants[0].nearestStation.stationId").value(yeoksam));
		areaRestaurants(host.token(), gangnam2, "&page=12")
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.restaurants.length()").value(0));
	}

	@Test
	void 동네_음식점은_종류로_거르고_후보에_올린_가게를_표시한다() throws Exception {
		venueVoteService.addCandidate(host.userId(), room.roomId(),
			new AddVenueCandidateRequest(gangnamGrill, null, null, null, null, null));

		// 묶음의 다른 노선 역 ID로 요청해도 같은 동네 (응답의 기준 역은 대표 역)
		areaRestaurants(host.token(), gangnamSinbundang, "&category=MEAT")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.station.stationId").value(gangnam2))
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.restaurants.length()").value(1))
			.andExpect(jsonPath("$.data.restaurants[0].restaurantId").value(gangnamGrill))
			.andExpect(jsonPath("$.data.restaurants[0].category").value("MEAT"))
			.andExpect(jsonPath("$.data.restaurants[0].added").value(true));
	}

	@Test
	void 동네_음식점은_가게_이름으로_검색한다() throws Exception {
		PlaceFixtures.restaurant(jdbcTemplate, "강남 BBQ 치킨", "PUB", null, 37.4980, 127.0277);
		PlaceFixtures.restaurant(jdbcTemplate, "강남 100%_한우", "MEAT", null, 37.4981, 127.0277);

		// 1km 밖(먼 고깃집)과 폐업한 가게는 이름이 맞아도 제외
		areaRestaurants(host.token(), gangnam2, "&query=고깃집")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.restaurants.length()").value(0));
		// 앞뒤 공백은 제거, 이름 어디에 있어도 검색
		areaRestaurants(host.token(), gangnam2, "&query=  숯불  ")
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("강남 숯불갈비")));
		// 대소문자 구분 없음
		areaRestaurants(host.token(), gangnam2, "&query=bbq")
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("강남 BBQ 치킨")));
		// %와 _는 글자 그대로 검색
		searchAround(host.token(), gangnam2, "%")
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("강남 100%_한우")));
		searchAround(host.token(), gangnam2, "_")
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("강남 100%_한우")));
		// 가까운 순: 강남 역 자리 가게가 먼저, 역삼(약 830m) 쪽이 나중
		areaRestaurants(host.token(), gangnam2, "&query=가게 10")
			.andExpect(jsonPath("$.data.restaurants[*].name",
				contains("강남 가게 100", "역삼 가게 100")));
		// 종류와 함께 사용 가능 (한우 약 22m, 숯불갈비 약 67m)
		areaRestaurants(host.token(), gangnam2, "&query=강남&category=MEAT")
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("강남 100%_한우", "강남 숯불갈비")));
		// 공백뿐이면 모든 가게
		areaRestaurants(host.token(), gangnam2, "&query=   ")
			.andExpect(jsonPath("$.data.hasNext").value(true));
	}

	@Test
	void 동네_음식점은_이름_검색으로도_페이지를_나눈다() throws Exception {
		// 역삼 가게 100곳: 20건씩 5페이지
		areaRestaurants(host.token(), gangnam2, "&query=역삼 가게&page=5")
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.restaurants.length()").value(20));
		areaRestaurants(host.token(), gangnam2, "&query=역삼 가게&page=4")
			.andExpect(jsonPath("$.data.hasNext").value(true));
		areaRestaurants(host.token(), gangnam2, "&query=" + "가".repeat(51))
			.andExpect(status().isBadRequest());
	}

	@Test
	void 동네_음식점과_음식점_검색은_후보를_올릴_수_있는지_canAdd로_알려준다() throws Exception {
		// 공식 회식: 방장만
		areaRestaurants(host.token(), gangnam2, "").andExpect(jsonPath("$.data.canAdd").value(true));
		areaRestaurants(noHome.token(), gangnam2, "").andExpect(jsonPath("$.data.canAdd").value(false));
		restaurantSearch(host.token(), "숯불").andExpect(jsonPath("$.data.canAdd").value(true));
		restaurantSearch(noHome.token(), "숯불").andExpect(jsonPath("$.data.canAdd").value(false));
		// 검색어가 비어 있어도 응답에 포함
		restaurantSearch(noHome.token(), "").andExpect(jsonPath("$.data.canAdd").value(false));

		// 확정된 동안은 방장도 추가 불가
		LocalDate date = LocalDate.now(TimeConfig.KOREA).plusDays(7);
		dateVoteService.addDateOption(host.userId(), room.roomId(), date);
		long dateOptionId = jdbcTemplate.queryForObject("SELECT max(id) FROM date_options", Long.class);
		venueVoteService.addCandidate(host.userId(), room.roomId(),
			new AddVenueCandidateRequest(gangnamGrill, null, null, null, null, null));
		long venueId = jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
		areaRestaurants(host.token(), gangnam2, "").andExpect(jsonPath("$.data.canAdd").value(false));
		restaurantSearch(host.token(), "숯불").andExpect(jsonPath("$.data.canAdd").value(false));

		// 번개: 누구나
		CreateRoomResponse flash = roomService.create(noHome.userId(), new CreateRoomRequest(RoomType.FLASH, "번개",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(host.userId(), flash.code(),
			new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null));
		mockMvc.perform(get("/api/rooms/{roomId}/areas/{stationId}/restaurants", flash.roomId(), gangnam2)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token()))
			.andExpect(jsonPath("$.data.canAdd").value(true));
	}

	@Test
	void 없는_역이나_잘못된_요청이면_오류다() throws Exception {
		areaRestaurants(host.token(), 999_999L, "")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("TRANSIT_404_1"));
		areaRestaurants(host.token(), gangnam2, "&category=PIZZA")
			.andExpect(status().isBadRequest());
		areaRestaurants(host.token(), gangnam2, "&page=0")
			.andExpect(status().isBadRequest());
	}

	/** 역 자리에 "{이름} 가게 001"부터 count곳 (종류 기타) */
	private void restaurants(String name, int count, double latitude, double longitude) {
		jdbcTemplate.update("""
			INSERT INTO restaurants (license_no, display_name, category, road_address, location, created_at, updated_at)
			SELECT gen_random_uuid()::text, ? || ' 가게 ' || lpad(i::text, 3, '0'), 'ETC', NULL,
			       ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, now(), now()
			FROM generate_series(1, ?) i""", name, longitude, latitude, count);
	}

	private void join(CreateUserResponse user) {
		roomService.join(user.userId(), room.code(),
			new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null));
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

	/** 주소에 직접 넣으면 %가 다시 인코딩되므로 param으로 전송 */
	private ResultActions searchAround(String token, long stationId, String query) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/areas/{stationId}/restaurants", room.roomId(), stationId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.param("query", query));
	}

	private ResultActions restaurantSearch(String token, String query) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/restaurants", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.param("query", query));
	}

	private ResultActions areas(String token) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/areas", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions areaRestaurants(String token, long stationId, String query) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/areas/{stationId}/restaurants?x=1" + query,
				room.roomId(), stationId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
