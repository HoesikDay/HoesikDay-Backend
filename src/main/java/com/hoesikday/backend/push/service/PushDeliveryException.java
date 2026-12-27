package com.hoesikday.backend.push.service;

import lombok.Getter;

/**
 * 푸시 전송 실패. 로그와 Kafka DLT에 남으므로 구독 주소 대신 푸시 서버 이름만 포함
 * (RestClient 예외의 메시지에는 구독 주소가 있어 원인 예외로 연결하지 않음)
 */
@Getter
public class PushDeliveryException extends RuntimeException {

	/** 다시 시도하면 성공할 수 있는 실패인지 (연결 실패, 429, 5xx) */
	private final boolean retryable;

	public PushDeliveryException(String message, boolean retryable) {
		super(message);
		this.retryable = retryable;
	}
}
