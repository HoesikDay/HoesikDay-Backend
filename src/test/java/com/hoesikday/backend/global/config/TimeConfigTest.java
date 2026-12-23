package com.hoesikday.backend.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TimeConfigTest {

	private TimeZone original;

	@BeforeEach
	void setUp() {
		original = TimeZone.getDefault();
		// 개발 PC는 이미 한국 시간이므로, 배포 서버처럼 UTC에서 시작해 고정 여부 확인
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

	@AfterEach
	void tearDown() {
		TimeZone.setDefault(original);
	}

	@Test
	void 설정을_만들면_기본_시간대가_한국_시간이_된다() {
		new TimeConfig();

		assertThat(ZoneId.systemDefault()).isEqualTo(TimeConfig.KOREA);
	}
}
