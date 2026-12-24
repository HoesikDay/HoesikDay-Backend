package com.hoesikday.backend.holiday.client;

/**
 * 특일정보 API 사용 불가 (인증키 없음, 연결 실패, 오류 응답, 형식 다름).
 * 사용자 요청이 아닌 공휴일 갱신 중에만 발생하므로 BusinessException 대신 별도 예외 사용
 */
public class SpecialDayApiException extends RuntimeException {

	public SpecialDayApiException(String message) {
		super(message);
	}
}
