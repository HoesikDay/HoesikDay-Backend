package com.hoesikday.backend.push.crypto;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.time.Duration;
import java.time.Instant;

/**
 * 알림을 보낸 서버를 증명하는 VAPID 인증 헤더 생성 (RFC 8292).
 * 푸시 서버 주소(origin)를 대상으로 하는 JWT를 ES256으로 서명, 브라우저 구독도 같은 공개키로 만들어야 함
 */
public final class VapidSigner {

	/** RFC 8292의 최대 유효 시간은 24시간 */
	private static final Duration EXPIRY = Duration.ofHours(12);
	private static final String HEADER = EcKeys.encodeBase64Url(
		"{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));

	private final ECPrivateKey privateKey;
	private final String publicKey;
	private final String subject;

	/** publicKey(65바이트 점)와 privateKey(32바이트 d)는 base64url, subject는 mailto: 또는 https: 형식의 연락처 */
	public VapidSigner(String publicKey, String privateKey, String subject) {
		this.privateKey = EcKeys.privateKey(EcKeys.decodeBase64Url(privateKey));
		// 형식만 확인하고 원래 값 그대로 전송
		EcKeys.publicKey(EcKeys.decodeBase64Url(publicKey));
		this.publicKey = publicKey.strip().replace("=", "");
		this.subject = subject;
	}

	public String authorization(URI endpoint, Instant now) {
		return "vapid t=" + token(endpoint, now) + ", k=" + publicKey;
	}

	String token(URI endpoint, Instant now) {
		String audience = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
		String claims = "{\"aud\":\"" + audience + "\",\"exp\":" + now.plus(EXPIRY).getEpochSecond()
			+ ",\"sub\":\"" + subject + "\"}";
		String signingInput = HEADER + "." + EcKeys.encodeBase64Url(claims.getBytes(StandardCharsets.UTF_8));
		try {
			// JWT(ES256)는 DER이 아닌 r || s (64바이트) 형식 사용
			Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
			signature.initSign(privateKey);
			signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
			return signingInput + "." + EcKeys.encodeBase64Url(signature.sign());
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("VAPID 서명을 만들지 못했습니다.", e);
		}
	}
}
