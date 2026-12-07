package com.hoesikday.backend.room.code;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InviteCodesTest {

	@Test
	void 헷갈리는_글자_없이_8자리다() {
		for (int i = 0; i < 1000; i++) {
			assertThat(InviteCodes.generate()).hasSize(8).matches("[" + InviteCodes.ALPHABET + "]+")
				.doesNotContain("0", "O", "1", "I", "L");
		}
	}

	@Test
	void 매번_다른_코드다() {
		Set<String> codes = new HashSet<>();
		for (int i = 0; i < 1000; i++) {
			codes.add(InviteCodes.generate());
		}
		assertThat(codes).hasSize(1000);
	}
}
