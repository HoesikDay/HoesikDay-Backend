package com.hoesikday.backend.holiday.client;

/**
 * 특일정보 API를 쓸 수 없음 (인증키 없음, 연결 실패, 오류 응답, 형식 다름).
 * 사용자 요청이 아니라 공휴일 갱신 중에만 나므로 API 오류 코드(BusinessException)가 아니다. 갱신 쪽에서 잡아 기록한다.
 */
public class SpecialDayApiException extends RuntimeException {

	public SpecialDayApiException(String message) {
		super(message);
	}
}
