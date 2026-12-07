package com.hoesikday.backend.holiday.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.holiday.client.SpecialDay;
import com.hoesikday.backend.holiday.client.SpecialDayApiException;
import com.hoesikday.backend.holiday.client.SpecialDayClient;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 공휴일 갱신이 DB를 받은 목록과 같게 맞추고, 실패하면 기존 데이터를 지키는지 확인한다 (API는 가짜) */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class HolidaySyncServiceTest {

	@Autowired
	private HolidaySyncService holidaySyncService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private SpecialDayClient specialDayClient;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE holidays");
		given(specialDayClient.hasServiceKey()).willReturn(true);
		given(specialDayClient.getHolidays(eq(2026), anyInt())).willReturn(List.of());
	}

	@Test
	void 받은_공휴일로_추가_이름_변경_삭제를_하고_다른_해는_건드리지_않는다() {
		insert("2026-05-05", "어린이날");
		insert("2026-06-03", "임시공휴일");
		insert("2027-01-01", "1월1일");
		given(specialDayClient.getHolidays(2026, 5)).willReturn(List.of(
			day("2026-05-05", "어린이날"), day("2026-05-24", "부처님오신날"), day("2026-05-25", "대체공휴일")));
		given(specialDayClient.getHolidays(2026, 12)).willReturn(List.of(day("2026-12-25", "기독탄신일")));

		assertThat(holidaySyncService.sync(2026)).isTrue();

		assertThat(holidays()).containsExactly(
			Map.entry("2026-05-05", "어린이날"),
			Map.entry("2026-05-24", "부처님오신날"),
			Map.entry("2026-05-25", "대체공휴일"),
			// 6월 3일 임시공휴일은 응답에 없으므로 지운다
			Map.entry("2026-12-25", "기독탄신일"),
			Map.entry("2027-01-01", "1월1일"));
	}

	@Test
	void 같은_날_공휴일이_겹치면_이름을_합친다() {
		given(specialDayClient.getHolidays(2026, 5)).willReturn(List.of(
			day("2026-05-05", "어린이날"), day("2026-05-05", "부처님오신날"), day("2026-05-05", "어린이날")));

		holidaySyncService.sync(2026);

		assertThat(holidays()).containsExactly(Map.entry("2026-05-05", "어린이날, 부처님오신날"));
	}

	@Test
	void 한_달이라도_실패하면_아무것도_바꾸지_않는다() {
		insert("2026-06-03", "임시공휴일");
		given(specialDayClient.getHolidays(2026, 1)).willReturn(List.of(day("2026-01-01", "1월1일")));
		given(specialDayClient.getHolidays(2026, 7)).willThrow(new SpecialDayApiException("장애"));

		assertThat(holidaySyncService.sync(2026)).isFalse();

		assertThat(holidays()).containsExactly(Map.entry("2026-06-03", "임시공휴일"));
	}

	@Test
	void 인증키가_없으면_부르지_않고_데이터를_지킨다() {
		insert("2026-12-25", "기독탄신일");
		given(specialDayClient.hasServiceKey()).willReturn(false);

		assertThat(holidaySyncService.sync(2026)).isFalse();

		verify(specialDayClient, never()).getHolidays(anyInt(), anyInt());
		assertThat(holidays()).containsExactly(Map.entry("2026-12-25", "기독탄신일"));
	}

	private void insert(String date, String name) {
		jdbcTemplate.update("INSERT INTO holidays (date, name) VALUES (?, ?)", LocalDate.parse(date), name);
	}

	private List<Map.Entry<String, String>> holidays() {
		return jdbcTemplate.query("SELECT date, name FROM holidays ORDER BY date",
			(rs, i) -> Map.entry(rs.getDate("date").toLocalDate().toString(), rs.getString("name")));
	}

	private static SpecialDay day(String date, String name) {
		return new SpecialDay(LocalDate.parse(date), name);
	}
}
