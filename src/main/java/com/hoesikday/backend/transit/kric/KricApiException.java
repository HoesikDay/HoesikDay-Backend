package com.hoesikday.backend.transit.kric;

/**
 * KRIC API를 쓸 수 없음 (서비스 키 없음, 연결 실패, 오류 응답, 형식 다름).
 * 사용자 요청이 아니라 수동 적재 중에만 나므로 API 오류 코드(BusinessException)가 아니다.
 */
public class KricApiException extends RuntimeException {

	public KricApiException(String message) {
		super(message);
	}
}
