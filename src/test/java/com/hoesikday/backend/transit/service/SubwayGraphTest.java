package com.hoesikday.backend.transit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.PlaceFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 지하철 그래프의 최단 시간 계산 (실제 PostgreSQL에 역·구간을 넣고 그래프를 다시 읽는다) */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SubwayGraphTest {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SubwayGraph subwayGraph;

	private long yeoksam;
	private long gangnam2;
	private long gangnamSinbundang;
	private long yangjae;
	private long gyodae;
	private long eungam;
	private long yeokchon;
	private long bulgwang;
	private long island;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
		yeoksam = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		gangnam2 = PlaceFixtures.station(jdbcTemplate, "강남", "2호선", 37.4979, 127.0276);
		gangnamSinbundang = PlaceFixtures.station(jdbcTemplate, "강남", "신분당선", 37.4966, 127.0283);
		yangjae = PlaceFixtures.station(jdbcTemplate, "양재", "신분당선", 37.4846, 127.0342);
		gyodae = PlaceFixtures.station(jdbcTemplate, "교대", "2호선", 37.4934, 127.0140);
		// 6호선 응암 순환: 응암 → 역촌 → 불광 → 응암, 한 방향으로만 돈다
		eungam = PlaceFixtures.station(jdbcTemplate, "응암", "6호선", 37.5986, 126.9156);
		yeokchon = PlaceFixtures.station(jdbcTemplate, "역촌", "6호선", 37.6060, 126.9227);
		bulgwang = PlaceFixtures.station(jdbcTemplate, "불광", "6호선", 37.6104, 126.9298);
		// 어느 구간에도 없는 역
		island = PlaceFixtures.station(jdbcTemplate, "외딴", "2호선", 37.40, 127.10);

		both(yeoksam, gangnam2, "1.50");
		both(gangnam2, gyodae, "2.00");
		both(gangnamSinbundang, yangjae, "3.00");
		edge(eungam, yeokchon, "RIDE", "2.00");
		edge(yeokchon, bulgwang, "RIDE", "2.00");
		edge(bulgwang, eungam, "RIDE", "3.00");
		// 같은 역 묶음의 환승
		edge(gangnam2, gangnamSinbundang, "TRANSFER", "4.00");
		edge(gangnamSinbundang, gangnam2, "TRANSFER", "4.00");
		subwayGraph.reload();
	}

	@AfterEach
	void tearDown() {
		// 다른 테스트가 빈 그래프로 시작하도록 되돌린다
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
		subwayGraph.reload();
	}

	@Test
	void 구간_시간을_더하고_환승_시간을_넣어_최단_시간을_구한다() {
		SubwayGraph.Reach fromYeoksam = subwayGraph.from(yeoksam);

		assertThat(fromYeoksam.minutes(gyodae).getAsDouble()).isCloseTo(3.5, within(0.001));
		// 역삼 → 강남(2호선) 1.5 + 환승 4 + 강남(신분당) → 양재 3
		assertThat(fromYeoksam.minutes(yangjae).getAsDouble()).isCloseTo(8.5, within(0.001));
	}

	@Test
	void 같은_역_묶음은_어느_노선으로든_타고_내린다() {
		// 강남 신분당선에서 출발해도 강남 2호선에서 바로 탈 수 있다 (환승 시간 없음)
		assertThat(subwayGraph.from(gangnamSinbundang).minutes(yeoksam).getAsDouble()).isCloseTo(1.5, within(0.001));
		// 도착도 묶음의 어느 역이든 된다: 양재 → 강남(신분당선)에서 내리면 강남 2호선까지 환승하지 않는다
		assertThat(subwayGraph.from(yangjae).minutes(gangnam2).getAsDouble()).isCloseTo(3.0, within(0.001));
	}

	@Test
	void 거꾸로_계산하면_각_역에서_도착역까지의_시간이고_한_방향_구간을_지킨다() {
		// 응암 → 역촌 2분, 역촌 → 응암은 불광을 돌아 5분 (한 방향 순환)
		assertThat(subwayGraph.from(eungam).minutes(yeokchon).getAsDouble()).isCloseTo(2.0, within(0.001));
		assertThat(subwayGraph.from(yeokchon).minutes(eungam).getAsDouble()).isCloseTo(5.0, within(0.001));

		SubwayGraph.Reach toEungam = subwayGraph.to(eungam);
		assertThat(toEungam.minutes(yeokchon).getAsDouble()).isCloseTo(5.0, within(0.001));
		assertThat(toEungam.minutes(bulgwang).getAsDouble()).isCloseTo(3.0, within(0.001));
	}

	@Test
	void 이어지지_않거나_그래프에_없는_역은_빈_값이다() {
		assertThat(subwayGraph.from(yeoksam).minutes(eungam)).isEmpty();
		assertThat(subwayGraph.from(yeoksam).minutes(island)).isEmpty();
		assertThat(subwayGraph.from(island).minutes(yeoksam)).isEmpty();
		assertThat(subwayGraph.from(-1).minutes(yeoksam)).isEmpty();
		assertThat(subwayGraph.from(yeoksam).minutes(-1)).isEmpty();
		// 출발역 자기 자신은 0분
		assertThat(subwayGraph.from(island).minutes(island).getAsDouble()).isZero();
	}

	private void both(long a, long b, String minutes) {
		edge(a, b, "RIDE", minutes);
		edge(b, a, "RIDE", minutes);
	}

	private void edge(long from, long to, String kind, String minutes) {
		jdbcTemplate.update("INSERT INTO subway_edges (from_station_id, to_station_id, kind, minutes) "
			+ "VALUES (?, ?, ?, ?::numeric)", from, to, kind, minutes);
	}
}
