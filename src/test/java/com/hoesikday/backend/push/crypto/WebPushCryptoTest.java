package com.hoesikday.backend.push.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

	private static final byte[] AUTH = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

	@Test
	void 브라우저가_자기_키로_본문을_풀_수_있다() throws Exception {
		KeyPair browser = EcKeys.generate();
		byte[] browserPublicKey = EcKeys.encode((ECPublicKey) browser.getPublic());
		byte[] plaintext = "{\"title\":\"송년회 확정\"}".getBytes(StandardCharsets.UTF_8);

		byte[] body = WebPushEncryption.encrypt(browserPublicKey, AUTH, plaintext);

		// salt(16) + rs(4) + idlen(1) + keyid(65) + 본문 + 0x02 + tag(16)
		assertThat(body).hasSize(86 + plaintext.length + 1 + 16);
		assertThat(WebPushDecryption.decrypt(body, browser, AUTH)).isEqualTo(plaintext);
		// 보낼 때마다 키와 salt가 새로 정해진다
		assertThat(WebPushEncryption.encrypt(browserPublicKey, AUTH, plaintext)).isNotEqualTo(body);
	}

	@Test
	void auth_비밀이_다르면_풀_수_없다() {
		KeyPair browser = EcKeys.generate();
		byte[] body = WebPushEncryption.encrypt(EcKeys.encode((ECPublicKey) browser.getPublic()), AUTH,
			"hi".getBytes(StandardCharsets.UTF_8));

		assertThatThrownBy(() -> WebPushDecryption.decrypt(body, browser, "fedcba9876543210".getBytes()))
			.isInstanceOf(javax.crypto.AEADBadTagException.class);
	}

	@Test
	void 키는_원시_바이트와_JDK_키로_오갈_수_있고_곡선_밖의_점은_거절한다() {
		KeyPair pair = EcKeys.generate();
		byte[] publicKey = EcKeys.encode((ECPublicKey) pair.getPublic());
		byte[] privateKey = EcKeys.encode((ECPrivateKey) pair.getPrivate());

		assertThat(publicKey).hasSize(65).startsWith(0x04);
		assertThat(EcKeys.publicKey(publicKey)).isEqualTo(pair.getPublic());
		assertThat(EcKeys.encode(EcKeys.privateKey(privateKey))).isEqualTo(privateKey);

		byte[] notOnCurve = publicKey.clone();
		notOnCurve[64] ^= 1;
		assertThatThrownBy(() -> EcKeys.publicKey(notOnCurve)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> EcKeys.publicKey(new byte[33])).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void VAPID_토큰은_푸시_서버_주소를_대상으로_공개키로_검증된다() throws Exception {
		KeyPair vapid = EcKeys.generate();
		String publicKey = EcKeys.encodeBase64Url(EcKeys.encode((ECPublicKey) vapid.getPublic()));
		String privateKey = EcKeys.encodeBase64Url(EcKeys.encode((ECPrivateKey) vapid.getPrivate()));
		VapidSigner signer = new VapidSigner(publicKey, privateKey, "mailto:test@example.com");
		Instant now = Instant.parse("2026-12-09T00:00:00Z");

		String header = signer.authorization(URI.create("https://fcm.googleapis.com/fcm/send/abc"), now);

		assertThat(header).startsWith("vapid t=").endsWith(", k=" + publicKey);
		String token = header.substring("vapid t=".length(), header.indexOf(", k="));
		String[] parts = token.split("\\.");
		String claims = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
		assertThat(claims).isEqualTo("{\"aud\":\"https://fcm.googleapis.com\",\"exp\":"
			+ (now.getEpochSecond() + 12 * 3600) + ",\"sub\":\"mailto:test@example.com\"}");

		Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
		verifier.initVerify(vapid.getPublic());
		verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
		assertThat(verifier.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
	}
}
