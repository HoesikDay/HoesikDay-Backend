package com.hoesikday.backend.restaurant.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RestaurantErrorCode implements ErrorCode {

	RESTAURANT_NOT_FOUND(HttpStatus.NOT_FOUND, "RESTAURANT_404", "음식점을 찾을 수 없습니다. 폐업했거나 없는 가게입니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
