package com.hoesikday.backend.user.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 기기 토큰 만들기와 해시.
 * <p>
 * 토큰 원문은 발급 응답으로 한 번만 내려주고, DB에는 SHA-256 해시만 저장한다.
 * DB가 유출돼도 해시로는 요청을 보낼 수 없다.
 * 토큰이 추측할 수 없는 난수(256비트)라 비밀번호처럼 느린 해시(BCrypt)나 salt가 필요 없고,
 * 같은 토큰은 항상 같은 해시가 되어 요청마다 해시로 바로 찾을 수 있다.
 */
public final class DeviceTokens {

	/** 토큰 난수 길이: 32바이트 = 256비트 */
	private static final int TOKEN_BYTES = 32;

	/** SecureRandom은 스레드 안전하다 */
	private static final SecureRandom RANDOM = new SecureRandom();

	private DeviceTokens() {
	}

	/** 새 토큰 원문. URL·헤더에 그대로 쓸 수 있는 Base64URL(패딩 없음) 43자 */
	public static String generate() {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** 토큰 원문의 SHA-256 해시 (소문자 hex 64자, device_tokens.token_hash) */
	public static String hash(String token) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			// SHA-256은 모든 Java 구현이 반드시 제공한다
			throw new IllegalStateException(e);
		}
	}
}
