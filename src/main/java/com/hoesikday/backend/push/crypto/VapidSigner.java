package com.hoesikday.backend.push.crypto;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.time.Duration;
import java.time.Instant;

/**
 * VAPID 인증 헤더 (RFC 8292). 푸시 서버에 "이 알림은 이 서버가 보냈다"를 증명한다.
 * <p>
 * 푸시 서버 주소(origin)를 대상으로 하는 JWT를 VAPID 개인키로 ES256 서명하고,
 * {@code Authorization: vapid t=<JWT>, k=<공개키>}로 보낸다. 브라우저 구독은 같은 공개키로 만든 것이어야 한다.
 */
public final class VapidSigner {

	/** JWT 유효 시간. RFC 8292는 24시간을 넘기지 말라고 한다 */
	private static final Duration EXPIRY = Duration.ofHours(12);
	private static final String HEADER = EcKeys.encodeBase64Url(
		"{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));

	private final ECPrivateKey privateKey;
	private final String publicKey;
	private final String subject;

	/**
	 * @param publicKey  VAPID 공개키 (base64url, 65바이트 점)
	 * @param privateKey VAPID 개인키 (base64url, 32바이트 d)
	 * @param subject    연락처 ({@code mailto:} 또는 {@code https:}). 푸시 서버가 문제가 있을 때 연락한다
	 */
	public VapidSigner(String publicKey, String privateKey, String subject) {
		this.privateKey = EcKeys.privateKey(EcKeys.decodeBase64Url(privateKey));
		// 형식만 확인하고 그대로 보낸다
		EcKeys.publicKey(EcKeys.decodeBase64Url(publicKey));
		this.publicKey = publicKey.strip().replace("=", "");
		this.subject = subject;
	}

	/** {@code endpoint}로 보낼 Authorization 헤더 값 */
	public String authorization(URI endpoint, Instant now) {
		return "vapid t=" + token(endpoint, now) + ", k=" + publicKey;
	}

	String token(URI endpoint, Instant now) {
		String audience = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
		String claims = "{\"aud\":\"" + audience + "\",\"exp\":" + now.plus(EXPIRY).getEpochSecond()
			+ ",\"sub\":\"" + subject + "\"}";
		String signingInput = HEADER + "." + EcKeys.encodeBase64Url(claims.getBytes(StandardCharsets.UTF_8));
		try {
			// JWT(ES256)는 DER이 아니라 r || s (64바이트)를 쓴다
			Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
			signature.initSign(privateKey);
			signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
			return signingInput + "." + EcKeys.encodeBase64Url(signature.sign());
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("VAPID 서명을 만들지 못했습니다.", e);
		}
	}
}
