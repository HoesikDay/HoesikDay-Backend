package com.hoesikday.backend.room.code;

import java.security.SecureRandom;

/**
 * 회식 초대 코드 만들기.
 * <p>
 * 초대 링크에 들어가는 값이라 추측할 수 없어야 한다. 순서 번호(회식 ID)를 쓰면 숫자만 바꿔 남의 회식을 열어 볼 수 있다.
 * 손으로 옮겨 적을 때 헷갈리는 글자(0·O, 1·I·L)는 뺐다. 31글자 × 8자리 ≈ 8.5 × 10^11 가지.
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
