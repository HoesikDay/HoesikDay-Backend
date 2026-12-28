package com.hoesikday.backend.address.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class BuildingKeyTest {

	@Test
	void 문자열로_바꿨다가_다시_읽으면_같다() {
		BuildingKey key = new BuildingKey("1168010100", "116803122010", "0", "152", "0");

		assertThat(key.value()).isEqualTo("1168010100-116803122010-0-152-0");
		assertThat(BuildingKey.parse(key.value())).isEqualTo(key);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "1168010100-116803122010-0-152", "1168010100-116803122010-2-152-0",
		"116801010-116803122010-0-152-0", "1168010100-116803122010-0-152-0-1", "abc"})
	void 형식이_다르면_예외가_난다(String value) {
		assertThatThrownBy(() -> BuildingKey.parse(value)).isInstanceOf(IllegalArgumentException.class);
	}
}
