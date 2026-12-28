package com.hoesikday.backend.room.code;

import java.security.SecureRandom;

/**
 * 추측할 수 없는 초대 코드 생성 (회식 ID를 쓰면 숫자만 바꿔 다른 회식 접근 가능).
 * 헷갈리는 글자(0·O, 1·I·L)는 제외, 31글자 × 8자리 ≈ 8.5 × 10^11가지
 */
public final class InviteCodes {

	static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	public static final int LENGTH = 8;

	private static final SecureRandom RANDOM = new SecureRandom();

	private InviteCodes() {
	}

	public static String generate() {
		StringBuilder code = new StringBuilder(LENGTH);
		for (int i = 0; i < LENGTH; i++) {
			code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}
}
