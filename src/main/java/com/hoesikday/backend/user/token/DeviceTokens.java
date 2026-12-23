package com.hoesikday.backend.user.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * DB가 유출돼도 쓸 수 없도록 토큰은 해시만 저장.
 * 256비트 난수라 추측할 수 없어 BCrypt나 salt 불필요, 같은 토큰은 항상 같은 해시라 바로 조회 가능
 */
public final class DeviceTokens {

	private static final int TOKEN_BYTES = 32;

	private static final SecureRandom RANDOM = new SecureRandom();

	private DeviceTokens() {
	}

	/** URL·헤더에 그대로 쓸 수 있는 Base64URL(패딩 없음) 43자 */
	public static String generate() {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** SHA-256 해시 (소문자 hex 64자) */
	public static String hash(String token) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			// SHA-256은 모든 Java 구현이 필수로 제공
			throw new IllegalStateException(e);
		}
	}
}
