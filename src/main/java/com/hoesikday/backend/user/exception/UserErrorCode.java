package com.hoesikday.backend.user.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserErrorCode implements ErrorCode {

	/** 집은 근처역과 주소 중 하나만 저장한다 */
	HOME_CONFLICT(HttpStatus.BAD_REQUEST, "USER_400_1", "집은 근처역과 주소 중 하나만 보내세요."),

	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_404", "사용자를 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
