package com.hoesikday.backend.global.config;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서버가 UTC로 실행되어도 "오늘"을 한국 날짜로 계산하기 위한 시계, 테스트에서는 날짜 고정에 사용.
 * 삭제·생성·수정 시각은 JVM 기본 시간대로 만들어지므로, 9시간 어긋나지 않도록 기본 시간대도 한국으로 고정.
 * main을 거치지 않는 @SpringBootTest에도 적용되도록 설정 클래스에서 지정
 */
@Configuration
public class TimeConfig {

	public static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	public TimeConfig() {
		TimeZone.setDefault(TimeZone.getTimeZone(KOREA));
	}

	@Bean
	public Clock clock() {
		return Clock.system(KOREA);
	}
}
