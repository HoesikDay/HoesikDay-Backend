package com.hoesikday.backend.push.crypto;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * 웹 푸시에 쓰는 P-256 키를 원시 바이트와 JDK 키 객체로 바꾼다.
 * <p>
 * 브라우저 구독의 {@code p256dh}와 VAPID 공개키는 압축하지 않은 점(65바이트: {@code 0x04 || x || y}),
 * VAPID 개인키는 스칼라 d(32바이트)를 base64url로 쓴다. JDK에는 이 형식을 바로 읽는 API가 없어 직접 바꾼다.
 */
public final class EcKeys {

	public static final int PUBLIC_KEY_LENGTH = 65;
	private static final int COORDINATE_LENGTH = 32;
	private static final ECParameterSpec P256 = p256();

	private EcKeys() {
	}

	public static ECPublicKey publicKey(byte[] uncompressed) {
		if (uncompressed.length != PUBLIC_KEY_LENGTH || uncompressed[0] != 0x04) {
			throw new IllegalArgumentException("P-256 공개키는 0x04로 시작하는 65바이트여야 합니다.");
		}
		BigInteger x = new BigInteger(1, Arrays.copyOfRange(uncompressed, 1, 1 + COORDINATE_LENGTH));
		BigInteger y = new BigInteger(1, Arrays.copyOfRange(uncompressed, 1 + COORDINATE_LENGTH, PUBLIC_KEY_LENGTH));
		// KeyFactory는 곡선 위의 점인지 확인하지 않는다. 곡선 밖의 점으로 ECDH를 하면 암호화가 깨지므로 직접 확인한다
		if (!isOnCurve(x, y)) {
			throw new IllegalArgumentException("P-256 곡선 위의 점이 아닙니다.");
		}
		try {
			return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), P256));
		} catch (GeneralSecurityException e) {
			throw new IllegalArgumentException("P-256 공개키가 아닙니다.", e);
		}
	}

	public static ECPrivateKey privateKey(byte[] d) {
		try {
			return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, d), P256));
		} catch (GeneralSecurityException e) {
			throw new IllegalArgumentException("P-256 개인키가 아닙니다.", e);
		}
	}

	/** 공개키를 압축하지 않은 점(65바이트)으로 */
	public static byte[] encode(ECPublicKey key) {
		byte[] out = new byte[PUBLIC_KEY_LENGTH];
		out[0] = 0x04;
		copyFixed(key.getW().getAffineX(), out, 1);
		copyFixed(key.getW().getAffineY(), out, 1 + COORDINATE_LENGTH);
		return out;
	}

	/** 개인키의 스칼라 d (32바이트) */
	public static byte[] encode(ECPrivateKey key) {
		byte[] out = new byte[COORDINATE_LENGTH];
		copyFixed(key.getS(), out, 0);
		return out;
	}

	public static KeyPair generate() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
			generator.initialize(P256);
			return generator.generateKeyPair();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	public static byte[] decodeBase64Url(String value) {
		// 패딩(=)이 있어도 없어도 읽는다
		return Base64.getUrlDecoder().decode(value.strip().replace("=", ""));
	}

	public static String encodeBase64Url(byte[] value) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
	}

	/** BigInteger를 앞을 0으로 채운 32바이트로 (부호 바이트가 붙거나 짧을 수 있다) */
	private static void copyFixed(BigInteger value, byte[] out, int offset) {
		byte[] bytes = value.toByteArray();
		int length = Math.min(bytes.length, COORDINATE_LENGTH);
		System.arraycopy(bytes, bytes.length - length, out, offset + COORDINATE_LENGTH - length, length);
	}

	/** y² = x³ + ax + b (mod p), 0 ≤ x, y < p */
	private static boolean isOnCurve(BigInteger x, BigInteger y) {
		BigInteger p = ((ECFieldFp) P256.getCurve().getField()).getP();
		if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0) {
			return false;
		}
		BigInteger left = y.pow(2).mod(p);
		BigInteger right = x.pow(3).add(P256.getCurve().getA().multiply(x)).add(P256.getCurve().getB()).mod(p);
		return left.equals(right);
	}

	private static ECParameterSpec p256() {
		try {
			AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
			parameters.init(new ECGenParameterSpec("secp256r1"));
			return parameters.getParameterSpec(ECParameterSpec.class);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
