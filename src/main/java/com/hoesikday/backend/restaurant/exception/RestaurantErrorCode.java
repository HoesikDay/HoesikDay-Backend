package com.hoesikday.backend.restaurant.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RestaurantErrorCode implements ErrorCode {

	RESTAURANT_NOT_FOUND(HttpStatus.NOT_FOUND, "RESTAURANT_404", "Restaurant을(를) 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
