package com.hoesikday.backend.push.crypto;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 구독한 브라우저만 풀 수 있는 푸시 본문 암호화 (RFC 8291, RFC 8188 aes128gcm).
 * 전송마다 새 키 쌍으로 브라우저 공개키와 ECDH 공유 비밀을 만들고, HKDF로 AES-128-GCM 키와 nonce 생성.
 * 본문이 4KB 이내라 레코드는 하나만 사용
 */
public final class WebPushEncryption {

	private static final int SALT_LENGTH = 16;
	private static final int RECORD_SIZE = 4096;
	private static final int TAG_BITS = 128;
	private static final byte LAST_RECORD_DELIMITER = 0x02;
	private static final SecureRandom RANDOM = new SecureRandom();

	private WebPushEncryption() {
	}

	/** userAgentPublicKey는 구독의 p256dh(65바이트), authSecret은 구독의 auth(16바이트) */
	public static byte[] encrypt(byte[] userAgentPublicKey, byte[] authSecret, byte[] plaintext) {
		byte[] salt = new byte[SALT_LENGTH];
		RANDOM.nextBytes(salt);
		return encrypt(userAgentPublicKey, authSecret, plaintext, EcKeys.generate(), salt);
	}

	/** 테스트에서 결과를 고정할 수 있도록 키 쌍과 salt를 받는 메서드 */
	static byte[] encrypt(byte[] userAgentPublicKey, byte[] authSecret, byte[] plaintext, KeyPair serverKeys,
		byte[] salt) {
		if (plaintext.length > RECORD_SIZE - 17 - 86) {
			throw new IllegalArgumentException("푸시 본문이 너무 깁니다: " + plaintext.length + "바이트");
		}
		try {
			ECPublicKey userAgentKey = EcKeys.publicKey(userAgentPublicKey);
			byte[] serverPublicKey = EcKeys.encode((ECPublicKey) serverKeys.getPublic());

			KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
			agreement.init(serverKeys.getPrivate());
			agreement.doPhase(userAgentKey, true);
			byte[] ecdhSecret = agreement.generateSecret();

			// IKM = HKDF(salt=auth, ikm=ecdh, info="WebPush: info" || 0x00 || ua_public || as_public, 32)
			byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), userAgentPublicKey,
				serverPublicKey);
			byte[] ikm = hkdf(authSecret, ecdhSecret, keyInfo, 32);

			byte[] contentKey = hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
			byte[] nonce = hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(contentKey, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
			byte[] ciphertext = cipher.doFinal(concat(plaintext, new byte[] {LAST_RECORD_DELIMITER}));

			// 헤더: salt(16) || rs(4) || idlen(1) || keyid(65)
			return ByteBuffer.allocate(SALT_LENGTH + 4 + 1 + serverPublicKey.length + ciphertext.length)
				.put(salt)
				.putInt(RECORD_SIZE)
				.put((byte) serverPublicKey.length)
				.put(serverPublicKey)
				.put(ciphertext)
				.array();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("푸시 본문을 암호화하지 못했습니다.", e);
		}
	}

	/** HKDF-SHA256 (RFC 5869). 결과가 32바이트 이하라 expand는 한 블록만 사용 */
	static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws GeneralSecurityException {
		byte[] prk = hmac(salt, ikm);
		byte[] okm = hmac(prk, concat(info, new byte[] {0x01}));
		return Arrays.copyOf(okm, length);
	}

	private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(key, "HmacSHA256"));
		return mac.doFinal(data);
	}

	private static byte[] concat(byte[]... parts) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (byte[] part : parts) {
			out.writeBytes(part);
		}
		return out.toByteArray();
	}
}
