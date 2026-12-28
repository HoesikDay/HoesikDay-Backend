package com.hoesikday.backend.user.token;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DeviceTokensTest {

	@Test
	void 토큰은_URL에_안전한_43자다() {
		String token = DeviceTokens.generate();

		assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");
	}

	@Test
	void 토큰은_매번_다르다() {
		Set<String> tokens = new HashSet<>();
		for (int i = 0; i < 1000; i++) {
			tokens.add(DeviceTokens.generate());
		}

		assertThat(tokens).hasSize(1000);
	}

	@Test
	void 해시는_SHA_256_소문자_hex다() {
		// FIPS 180-2 표준 테스트 값: SHA-256("abc")
		assertThat(DeviceTokens.hash("abc"))
			.isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
	}
}
