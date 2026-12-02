package com.hoesikday.backend.user.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserErrorCode implements ErrorCode {

	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_404", "User을(를) 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
