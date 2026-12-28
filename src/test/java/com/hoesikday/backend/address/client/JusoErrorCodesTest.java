package com.hoesikday.backend.address.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class JusoErrorCodesTest {

	@Test
	void 코드_0만_정상이다() {
		assertThat(JusoErrorCodes.isOk("0")).isTrue();
		assertThat(JusoErrorCodes.isOk("E0001")).isFalse();
		assertThat(JusoErrorCodes.isOk(null)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"E0001", "E0014"})
	void 승인키_오류는_입력값_오류가_아니다(String errorCode) {
		assertThat(JusoErrorCodes.isKeyError(errorCode)).isTrue();
		assertThat(JusoErrorCodes.isInputError(errorCode)).isFalse();
	}

	@Test
	void 나머지_E_코드는_입력값_오류다() {
		assertThat(JusoErrorCodes.isKeyError("E0006")).isFalse();
		assertThat(JusoErrorCodes.isInputError("E0006")).isTrue();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = "-999")
	void 코드가_없거나_시스템_오류면_어느_쪽도_아니다(String errorCode) {
		assertThat(JusoErrorCodes.isKeyError(errorCode)).isFalse();
		assertThat(JusoErrorCodes.isInputError(errorCode)).isFalse();
	}
}
