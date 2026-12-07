package com.hoesikday.backend.global.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * "오늘"을 정하는 시계. 회식 날짜는 한국 날짜이므로 서버가 UTC로 돌아도 한국 시간으로 계산한다.
 * LocalDate.now()를 직접 부르지 않고 이 빈을 받아 쓰면, 테스트에서 날짜를 고정할 수도 있다.
 */
@Configuration
public class TimeConfig {

	public static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	@Bean
	public Clock clock() {
		return Clock.system(KOREA);
	}
}
