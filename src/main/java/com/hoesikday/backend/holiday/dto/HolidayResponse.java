package com.hoesikday.backend.holiday.dto;

import com.hoesikday.backend.holiday.entity.Holiday;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

@Schema(description = "공휴일")
public record HolidayResponse(
	@Schema(description = "날짜", example = "2026-12-25")
	LocalDate date,

	@Schema(description = "이름. 같은 날 공휴일이 겹치면 쉼표로 합친다", example = "기독탄신일")
	String name
) {

	public static HolidayResponse of(Holiday holiday) {
		return new HolidayResponse(holiday.getDate(), holiday.getName());
	}
}
