package com.hoesikday.backend.restaurant.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.lessThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import java.time.LocalTime;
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

/** 회식방 음식점 검색 API를 실제 PostgreSQL(PostGIS·pg_trgm) 컨테이너와 함께 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RestaurantSearchControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	@Autowired
	private RoomService roomService;

	private CreateUserResponse host;
	private CreateRoomResponse room;
	private long yeoksamStation;
	private long gangnamStation;
	private long yeoksamGrill;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations CASCADE");
		host = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
		// 회사: 강남 테헤란로 152 (37.50002, 127.03651)
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.FLASH, "번개", TestAddresses.GANGNAM,
			TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));

		yeoksamStation = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		gangnamStation = PlaceFixtures.station(jdbcTemplate, "강남", "2호선", 37.4979, 127.0276);
		PlaceFixtures.station(jdbcTemplate, "강남", "신분당선", 37.4966, 127.0283);

		yeoksamGrill = PlaceFixtures.restaurant(jdbcTemplate, "역삼 숯불갈비", "MEAT", "서울특별시 강남구 테헤란로 150",
			37.5003, 127.0368);
		// 신분당선 강남 바로 옆 (2호선 강남보다 가깝다)
		PlaceFixtures.restaurant(jdbcTemplate, "강남역 숯불갈비", "MEAT", null, 37.4967, 127.0283);
		PlaceFixtures.restaurant(jdbcTemplate, "판교 숯불갈비", "MEAT", "경기도 성남시 분당구 판교역로 10", 37.3948, 127.1112);
		PlaceFixtures.close(jdbcTemplate,
			PlaceFixtures.restaurant(jdbcTemplate, "폐업 숯불갈비", "MEAT", null, 37.5001, 127.0366));
		PlaceFixtures.restaurant(jdbcTemplate, "을지로 노가리", "PUB", null, 37.5660, 126.9910);
	}

	@Test
	void 이름으로_찾고_회식_회사에서_가까운_순으로_준다() throws Exception {
		search(host.token(), "숯불갈비", 1)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.page").value(1))
			.andExpect(jsonPath("$.data.hasNext").value(false))
			// 폐업한 가게는 빠진다
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("역삼 숯불갈비", "강남역 숯불갈비", "판교 숯불갈비")))
			.andExpect(jsonPath("$.data.restaurants[0].restaurantId").value(yeoksamGrill))
			.andExpect(jsonPath("$.data.restaurants[0].category").value("MEAT"))
			.andExpect(jsonPath("$.data.restaurants[0].roadAddress").value("서울특별시 강남구 테헤란로 150"))
			.andExpect(jsonPath("$.data.restaurants[0].distanceMeters").value(lessThan(100)))
			.andExpect(jsonPath("$.data.restaurants[0].added").value(false))
			.andExpect(jsonPath("$.data.restaurants[1].roadAddress").doesNotExist());
	}

	@Test
	void 가게마다_2km_안의_가장_가까운_역을_대표_역으로_붙인다() throws Exception {
		search(host.token(), "숯불갈비", 1)
			.andExpect(jsonPath("$.data.restaurants[0].nearestStation.stationId").value(yeoksamStation))
			.andExpect(jsonPath("$.data.restaurants[0].nearestStation.name").value("역삼"))
			// 신분당선 강남이 더 가까워도 같은 이름·지역 묶음의 대표 역(가장 작은 ID)으로 준다
			.andExpect(jsonPath("$.data.restaurants[1].nearestStation.stationId").value(gangnamStation))
			// 판교에는 2km 안에 역이 없다
			.andExpect(jsonPath("$.data.restaurants[2].nearestStation").doesNotExist());
	}

	@Test
	void 이미_후보로_올린_가게는_added로_알려준다() throws Exception {
		mockMvc.perform(post("/api/rooms/{roomId}/venue-candidates", room.roomId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + host.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"restaurantId\":%d}".formatted(yeoksamGrill)))
			.andExpect(status().isCreated());

		search(host.token(), "숯불갈비", 1)
			.andExpect(jsonPath("$.data.restaurants[0].added").value(true))
			.andExpect(jsonPath("$.data.restaurants[1].added").value(false));
	}

	@Test
	void 한_페이지는_20건이고_다음_페이지가_있는지_알려준다() throws Exception {
		for (int i = 1; i <= 21; i++) {
			PlaceFixtures.restaurant(jdbcTemplate, "체인 국밥 " + i + "호점", "KOREAN", null, 37.50 + i * 0.001, 127.04);
		}

		search(host.token(), "체인 국밥", 1)
			.andExpect(jsonPath("$.data.hasNext").value(true))
			.andExpect(jsonPath("$.data.restaurants.length()").value(20))
			.andExpect(jsonPath("$.data.restaurants[0].name").value("체인 국밥 1호점"));
		search(host.token(), "체인 국밥", 2)
			.andExpect(jsonPath("$.data.page").value(2))
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.restaurants[*].name", contains("체인 국밥 21호점")));
	}

	@Test
	void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() throws Exception {
		PlaceFixtures.restaurant(jdbcTemplate, "100%_갈비", "MEAT", null, 37.5003, 127.0368);

		search(host.token(), "%", 1).andExpect(jsonPath("$.data.restaurants[*].name", contains("100%_갈비")));
		search(host.token(), "_", 1).andExpect(jsonPath("$.data.restaurants[*].name", contains("100%_갈비")));
	}

	@Test
	void 검색어가_비어_있으면_빈_결과다() throws Exception {
		search(host.token(), "  ", 1)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.restaurants.length()").value(0))
			.andExpect(jsonPath("$.data.hasNext").value(false));
	}

	@Test
	void 참여하지_않은_회식에서는_검색할_수_없다() throws Exception {
		CreateUserResponse outsider = userService.create(
			new CreateUserRequest("이과장", null, null, null, null, null, null, null, null), "JUnit");

		search(outsider.token(), "숯불갈비", 1)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ROOM_404"));
		mockMvc.perform(get("/api/rooms/{roomId}/restaurants", room.roomId()).param("query", "갈비"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void 페이지가_범위를_벗어나면_400이다() throws Exception {
		search(host.token(), "숯불갈비", 0).andExpect(status().isBadRequest());
		search(host.token(), "숯불갈비", 101).andExpect(status().isBadRequest());
	}

	private ResultActions search(String token, String query, int page) throws Exception {
		return mockMvc.perform(get("/api/rooms/{roomId}/restaurants", room.roomId())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.param("query", query)
			.param("page", String.valueOf(page)));
	}
}
