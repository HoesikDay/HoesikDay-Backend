package com.hoesikday.backend.address.client;

import java.util.Set;

/** 행안부 주소 검색·좌표제공 API가 함께 쓰는 errorCode 구분. 둘 다 아닌 오류는 시스템 오류 (-999 등) */
final class JusoErrorCodes {

	private static final String OK = "0";

	/** E0001 승인되지 않은 키, E0014 개발 승인키 기간 만료 */
	private static final Set<String> KEY_ERRORS = Set.of("E0001", "E0014");

	private static final String INPUT_ERROR_PREFIX = "E";

	private JusoErrorCodes() {
	}

	static boolean isOk(String errorCode) {
		return OK.equals(errorCode);
	}

	static boolean isKeyError(String errorCode) {
		// Set.of는 contains(null)에서 예외 발생
		return errorCode != null && KEY_ERRORS.contains(errorCode);
	}

	/** 검색어, 식별값 등 보낸 값의 문제 */
	static boolean isInputError(String errorCode) {
		return errorCode != null && errorCode.startsWith(INPUT_ERROR_PREFIX) && !isKeyError(errorCode);
	}
}
