package com.hoesikday.backend.holiday.controller;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.service.UserService;
import java.time.LocalDate;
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

/** 기간별 공휴일 조회 API */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HolidayControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	private String token;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users, holidays CASCADE");
		token = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit").token();
		for (String[] row : new String[][] {
			{"2026-11-30", "가짜 공휴일"}, {"2026-12-25", "기독탄신일"}, {"2027-01-01", "1월1일"},
			{"2027-02-01", "가짜 공휴일"}}) {
			jdbcTemplate.update("INSERT INTO holidays (date, name) VALUES (?, ?)", LocalDate.parse(row[0]), row[1]);
		}
	}

	@Test
	void 기간_안의_공휴일을_양_끝_포함해_날짜순으로_준다() throws Exception {
		holidays("from=2026-12-01&to=2027-01-01")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].date", contains("2026-12-25", "2027-01-01")))
			.andExpect(jsonPath("$.data[0].name").value("기독탄신일"));
		holidays("from=2026-12-02&to=2026-12-24").andExpect(jsonPath("$.data.length()").value(0));
		// 하루만, 그리고 정확히 366일은 된다
		holidays("from=2026-12-25&to=2026-12-25").andExpect(jsonPath("$.data.length()").value(1));
		holidays("from=2026-11-30&to=2027-11-30").andExpect(status().isOk());
	}

	@Test
	void 기간이_거꾸로이거나_366일을_넘거나_형식이_틀리면_400이다() throws Exception {
		holidays("from=2027-01-01&to=2026-12-01")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("HOLIDAY_400_1"));
		holidays("from=2026-11-30&to=2027-12-01")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("HOLIDAY_400_1"));
		holidays("from=2026-12-01").andExpect(status().isBadRequest());
		holidays("from=2026/12/01&to=2026-12-31").andExpect(status().isBadRequest());
	}

	@Test
	void 토큰_없이도_조회할_수_있다() throws Exception {
		// 회식 만들기 단계의 처음 쓰는 방장은 아직 토큰이 없다
		mockMvc.perform(get("/api/holidays?from=2026-12-01&to=2027-01-01"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data[*].date", contains("2026-12-25", "2027-01-01")));
	}

	private ResultActions holidays(String query) throws Exception {
		return mockMvc.perform(get("/api/holidays?" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
