package com.hoesikday.backend.push.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PushErrorCode implements ErrorCode {

	INVALID_SUBSCRIPTION(HttpStatus.BAD_REQUEST, "PUSH_400_1", "브라우저 푸시 구독 정보가 올바르지 않습니다."),
	UNSUPPORTED_PUSH_SERVICE(HttpStatus.BAD_REQUEST, "PUSH_400_2", "지원하지 않는 푸시 서버 주소입니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
