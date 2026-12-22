package com.hoesikday.backend.global.config;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 한국 시간 설정.
 * <p>
 * "오늘"을 정하는 시계: 회식 날짜는 한국 날짜이므로 서버가 UTC로 돌아도 한국 시간으로 계산한다.
 * LocalDate.now()를 직접 부르지 않고 이 빈을 받아 쓰면, 테스트에서 날짜를 고정할 수도 있다.
 * <p>
 * JVM 기본 시간대도 한국으로 고정한다. 저장 시각(삭제·나간 시각, JPA auditing의 생성·수정 시각)은 기본 시간대로 만들어지는데,
 * 서버 기본 시간대가 UTC면 시계로 만든 시각(확정·투표 시각)보다 9시간 이르게 저장된다.
 * 컬럼이 timestamp without time zone이라 DB 시간대는 저장 값에 영향을 주지 않는다.
 * main이 아니라 설정에서 정해야 main을 거치지 않는 @SpringBootTest에서도 같은 시간대로 돈다.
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
