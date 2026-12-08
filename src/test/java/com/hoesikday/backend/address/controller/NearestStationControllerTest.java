package com.hoesikday.backend.address.controller;

import static com.hoesikday.backend.support.TestAddresses.DOWN_KEY;
import static com.hoesikday.backend.support.TestAddresses.GANGNAM_KEY;
import static com.hoesikday.backend.support.TestAddresses.NO_COORD_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.FakeJusoCoordConfiguration.FakeJusoCoordClient;
import com.hoesikday.backend.support.PlaceFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 고른 주소의 가장 가까운 역 미리보기 (GET /api/addresses/nearest-station).
 * 행안부 좌표 API는 가짜(FakeJusoCoordConfiguration)이고, 가까운 역은 테스트 DB(PostGIS)에서 실제로 찾는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NearestStationControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private FakeJusoCoordClient fakeJusoCoordClient;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, rooms, subway_stations CASCADE");
		fakeJusoCoordClient.resetCalls();
	}

	@Test
	void 토큰_없이_고른_주소의_가장_가까운_역_묶음을_주고_저장하지_않는다() throws Exception {
		// 테헤란로 152(37.50002, 127.03651) 기준: 역삼 약 300m, 강남 약 800m
		long yeoksam = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		PlaceFixtures.station(jdbcTemplate, "강남", "2호선", 37.4979, 127.0276);
		// 같은 이름·지역의 다른 노선은 한 묶음으로 나온다
		PlaceFixtures.station(jdbcTemplate, "역삼", "9호선", 37.5005, 127.0365);

		nearestStation(GANGNAM_KEY)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.station.stationId").value(yeoksam))
			.andExpect(jsonPath("$.data.station.name").value("역삼"))
			.andExpect(jsonPath("$.data.station.lines", contains("2호선", "9호선")));

		assertThat(fakeJusoCoordClient.calls()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
	}

	@Test
	void 십_km_안에_역이_없으면_station이_null이다() throws Exception {
		// 테헤란로 152에서 10km 넘게 떨어진 역 (인천)
		PlaceFixtures.station(jdbcTemplate, "인천", "1호선", 37.4762, 126.6168);

		nearestStation(GANGNAM_KEY)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.station").doesNotExist());
	}

	@Test
	void 주소_식별값이_없거나_형식이_틀리면_400이다() throws Exception {
		mockMvc.perform(get("/api/addresses/nearest-station"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_3"));
		nearestStation("  ")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_3"));
		nearestStation("not-a-key")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_3"));
		assertThat(fakeJusoCoordClient.calls()).isZero();
	}

	@Test
	void 좌표가_없는_주소는_400이고_행안부_장애는_503이다() throws Exception {
		nearestStation(NO_COORD_KEY)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_2"));
		nearestStation(DOWN_KEY)
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("ADDRESS_503_2"));
	}

	private ResultActions nearestStation(String addressKey) throws Exception {
		return mockMvc.perform(get("/api/addresses/nearest-station").param("addressKey", addressKey));
	}
}
