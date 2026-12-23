package com.hoesikday.backend.transit.kric;

/**
 * KRIC API 사용 불가 (서비스 키 없음, 연결 실패, 오류 응답).
 * 사용자 요청이 아닌 수동 적재 중에만 발생해 BusinessException이 아님
 */
public class KricApiException extends RuntimeException {

	public KricApiException(String message) {
		super(message);
	}
}
