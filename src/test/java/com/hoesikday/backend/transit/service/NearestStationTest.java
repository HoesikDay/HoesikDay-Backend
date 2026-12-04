package com.hoesikday.backend.transit.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.transit.entity.SubwayStation;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 좌표에서 가장 가까운 역 찾기를 실제 PostGIS로 확인한다. 역 좌표는 실제 위치에 가깝게 넣었다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NearestStationTest {

	/** 테헤란로 152 (강남파이낸스센터). 역삼역까지 약 100m, 강남역까지 약 800m */
	private static final double TEHERAN_LAT = 37.5000;
	private static final double TEHERAN_LNG = 127.0364;

	@Autowired
	private StationService stationService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long gangnam2;
	private long yeoksam;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, subway_stations CASCADE");
		gangnam2 = station("강남", "2호선", 37.4979, 127.0276);
		yeoksam = station("역삼", "2호선", 37.5006, 127.0366);
		station("선릉", "2호선", 37.5045, 127.0490);
	}

	@Test
	void 가장_가까운_역을_찾는다() {
		Optional<SubwayStation> nearest = stationService.findNearest(GeoPoints.of(TEHERAN_LAT, TEHERAN_LNG));

		assertThat(nearest).map(SubwayStation::getId).contains(yeoksam);
	}

	@Test
	void 호선이_여러_개인_역은_대표_역으로_돌려준다() {
		// 강남역 바로 옆: 가장 가까운 건 신분당선 강남이지만, 묶음의 대표(가장 작은 ID)인 2호선 강남을 돌려준다
		station("강남", "신분당선", 37.4960, 127.0280);

		Optional<SubwayStation> nearest = stationService.findNearest(GeoPoints.of(37.4961, 127.0281));

		assertThat(nearest).map(SubwayStation::getId).contains(gangnam2);
	}

	@Test
	void 거리_제한_안에_역이_없으면_빈_값이다() {
		// 부산시청 (수도권 역에서 300km 이상)
		assertThat(stationService.findNearest(GeoPoints.of(35.1798, 129.0750))).isEmpty();

		// 강남역에서 서쪽으로 약 11km (위도 37.5에서 경도 1도 ≈ 88km)
		assertThat(stationService.findNearest(GeoPoints.of(37.4979, 127.0276 - 0.125))).isEmpty();
		// 약 9km
		assertThat(stationService.findNearest(GeoPoints.of(37.4979, 127.0276 - 0.102))).map(SubwayStation::getId)
			.contains(gangnam2);
	}

	private long station(String name, String line, double latitude, double longitude) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES (?, ?, 'SEOUL', ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)
			RETURNING id""", Long.class, name, line, longitude, latitude);
	}
}
