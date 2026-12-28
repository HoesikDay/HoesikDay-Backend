package com.hoesikday.backend.holiday.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum HolidayErrorCode implements ErrorCode {
	INVALID_RANGE(HttpStatus.BAD_REQUEST, "HOLIDAY_400_1", "조회 기간이 올바르지 않습니다. from은 to보다 늦을 수 없고, 기간은 366일 이하여야 합니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
