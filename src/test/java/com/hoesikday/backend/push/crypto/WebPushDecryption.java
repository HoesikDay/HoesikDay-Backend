package com.hoesikday.backend.push.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** 테스트용: 브라우저 쪽에서 하는 복호화 (RFC 8291). 서버가 만든 본문을 브라우저가 풀 수 있는지 확인한다 */
public final class WebPushDecryption {

	private WebPushDecryption() {
	}

	public static byte[] decrypt(byte[] body, KeyPair userAgentKeys, byte[] authSecret) throws Exception {
		ByteBuffer buffer = ByteBuffer.wrap(body);
		byte[] salt = new byte[16];
		buffer.get(salt);
		int recordSize = buffer.getInt();
		if (recordSize != 4096) {
			throw new IllegalStateException("record size " + recordSize);
		}
		byte[] serverPublicKey = new byte[buffer.get()];
		buffer.get(serverPublicKey);
		byte[] ciphertext = new byte[buffer.remaining()];
		buffer.get(ciphertext);

		byte[] userAgentPublicKey = EcKeys.encode((ECPublicKey) userAgentKeys.getPublic());
		KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
		agreement.init(userAgentKeys.getPrivate());
		agreement.doPhase(EcKeys.publicKey(serverPublicKey), true);
		byte[] ecdhSecret = agreement.generateSecret();

		byte[] keyInfo = ByteBuffer.allocate(14 + 65 + 65)
			.put("WebPush: info\0".getBytes(StandardCharsets.US_ASCII))
			.put(userAgentPublicKey)
			.put(serverPublicKey)
			.array();
		byte[] ikm = WebPushEncryption.hkdf(authSecret, ecdhSecret, keyInfo, 32);
		byte[] key = WebPushEncryption.hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII),
			16);
		byte[] nonce = WebPushEncryption.hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII),
			12);

		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
		byte[] padded = cipher.doFinal(ciphertext);
		if (padded[padded.length - 1] != 0x02) {
			throw new IllegalStateException("마지막 레코드 표시(0x02)가 없습니다.");
		}
		return Arrays.copyOf(padded, padded.length - 1);
	}
}
