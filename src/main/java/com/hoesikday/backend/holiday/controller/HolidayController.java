package com.hoesikday.backend.holiday.controller;

import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.holiday.dto.HolidayResponse;
import com.hoesikday.backend.holiday.service.HolidayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "공휴일", description = "날짜 후보를 고르는 달력의 공휴일 표시")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/holidays")
public class HolidayController {

	private final HolidayService holidayService;

	@Operation(
		summary = "기간 안의 공휴일",
		description = """
			- 토큰 없이 호출 가능
			- 시작과 끝 날짜를 포함해 날짜순으로 조회, 공휴일이 없으면 빈 목록
			- 대체공휴일·임시공휴일 포함, 매일 새벽 올해와 내년 공휴일 갱신
			- 같은 날 공휴일이 겹치면 이름을 쉼표로 합침 (예: "어린이날, 부처님오신날")

			**오류**
			- 400 `HOLIDAY_400_1`: `from`이 `to`보다 늦거나 기간이 366일을 넘음
			""")
	@GetMapping
	public ApiResponse<List<HolidayResponse>> getHolidays(
		@Parameter(description = "시작 날짜 (yyyy-MM-dd)", example = "2026-12-01")
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
		@Parameter(description = "끝 날짜 (yyyy-MM-dd, 포함)", example = "2027-01-31")
		@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return ApiResponse.ok(holidayService.getHolidays(from, to));
	}
}
