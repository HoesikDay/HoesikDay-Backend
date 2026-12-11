package com.hoesikday.backend.transit.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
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
 * 역 검색 API를 실제 PostgreSQL 컨테이너와 함께 요청부터 JSON 응답까지 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StationControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long gangnam2;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
		gangnam2 = station("강남", "2호선", "SEOUL");
		station("강남", "신분당선", "SEOUL");
		station("강남구청", "7호선", "SEOUL");
		station("시청", "1호선", "SEOUL");
		station("시청", "2호선", "SEOUL");
		station("하남시청", "5호선", "GYEONGGI");
		station("수원시청", "수인분당선", "GYEONGGI");
		station("시청·용인대", "용인에버라인", "GYEONGGI");
		station("양평", "5호선", "SEOUL");
		station("양평", "경의중앙선", "GYEONGGI");
		station("역삼", "2호선", "SEOUL");
	}

	@Test
	void 같은_이름_같은_지역의_역은_호선을_묶어_하나로_돌려준다() throws Exception {
		search("강남")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data[0].stationId").value(gangnam2))
			.andExpect(jsonPath("$.data[0].name").value("강남"))
			.andExpect(jsonPath("$.data[0].region").value("SEOUL"))
			.andExpect(jsonPath("$.data[0].regionLabel").value("서울"))
			.andExpect(jsonPath("$.data[0].lines", contains("2호선", "신분당선")));
	}

	@Test
	void 이름이_같아도_지역이_다르면_따로_돌려준다() throws Exception {
		search("양평")
			.andExpect(jsonPath("$.data", hasSize(2)))
			.andExpect(jsonPath("$.data[*].region", contains("SEOUL", "GYEONGGI")))
			.andExpect(jsonPath("$.data[0].lines", contains("5호선")))
			.andExpect(jsonPath("$.data[1].lines", contains("경의중앙선")));
	}

	@Test
	void 같은_이름_시작하는_이름_들어간_이름_순으로_정렬한다() throws Exception {
		// 같은 순위 안에서는 짧은 이름부터, 길이가 같으면 이름순
		search("시청")
			.andExpect(jsonPath("$.data[*].name", contains("시청", "시청·용인대", "수원시청", "하남시청")));
	}

	@Test
	void 검색어의_공백과_끝의_역은_무시한다() throws Exception {
		search(" 강남 역 ").andExpect(jsonPath("$.data[*].name", contains("강남", "강남구청")));
		search("강남역").andExpect(jsonPath("$.data[*].name", contains("강남", "강남구청")));
	}

	@Test
	void 역_한_글자는_떼지_않고_그대로_찾는다() throws Exception {
		search("역").andExpect(jsonPath("$.data[*].name", contains("역삼")));
	}

	@Test
	void 검색어가_없거나_비어_있으면_빈_목록이다() throws Exception {
		mockMvc.perform(get("/api/stations"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data", empty()));
		search("   ").andExpect(jsonPath("$.data", empty()));
	}

	@Test
	void 검색어의_퍼센트와_밑줄은_와일드카드가_아니다() throws Exception {
		search("%").andExpect(jsonPath("$.data", empty()));
		search("_").andExpect(jsonPath("$.data", empty()));
	}

	@Test
	void 초성으로_찾는다() throws Exception {
		search("ㄱㄴ").andExpect(jsonPath("$.data[*].name", contains("강남", "강남구청")));
		search("강ㄴ").andExpect(jsonPath("$.data[*].name", contains("강남", "강남구청")));
		search("강남ㄱ").andExpect(jsonPath("$.data[*].name", contains("강남구청")));
	}

	@Test
	void 초성으로_찾아도_같은_이름_시작하는_이름_들어간_이름_순이다() throws Exception {
		search("ㅅㅊ").andExpect(jsonPath("$.data[*].name", contains("시청", "시청·용인대", "수원시청", "하남시청")));
	}

	@Test
	void 초성_한_글자는_그_초성으로_시작하는_역만_찾는다() throws Exception {
		// ㅇ이 들어간 수원시청·시청·용인대는 나오지 않는다
		search("ㅇ")
			.andExpect(jsonPath("$.data[*].name", contains("양평", "양평", "역삼")))
			.andExpect(jsonPath("$.data[*].region", contains("SEOUL", "GYEONGGI", "SEOUL")));
	}

	@Test
	void 입력_중인_마지막_글자까지_찾는다() throws Exception {
		// "강"을 치는 중 → 가
		search("가").andExpect(jsonPath("$.data[*].name", contains("강남", "강남구청")));
		// "하남"을 치는 중 → 하나
		search("하나").andExpect(jsonPath("$.data[*].name", contains("하남시청")));
		// "역삼"을 치는 중 → 역사 (사 + 받침 ㅁ)
		search("역사").andExpect(jsonPath("$.data[*].name", contains("역삼")));
	}

	@Test
	void 결과는_최대_20개다() throws Exception {
		for (int i = 1; i <= 25; i++) {
			station("테스트" + i, "1호선", "SEOUL");
		}

		search("테스트").andExpect(jsonPath("$.data", hasSize(20)));
	}

	private ResultActions search(String query) throws Exception {
		return mockMvc.perform(get("/api/stations").param("query", query));
	}

	private long station(String name, String line, String region) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES (?, ?, ?, ST_SetSRID(ST_MakePoint(127.0, 37.5), 4326)::geography)
			RETURNING id
			""", Long.class, name, line, region);
	}
}
