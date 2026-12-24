package com.hoesikday.backend.route.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.route.config.KakaoDailyLimitProperties;
import com.hoesikday.backend.route.service.KakaoQuota.Use;
import com.hoesikday.backend.support.InMemoryQuotaStore;
import com.hoesikday.backend.support.MutableClock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class KakaoQuotaMetricsTest {

	/** 2026-12-18 23:50 (한국 시간) */
	private final MutableClock clock = new MutableClock(
		LocalDateTime.of(2026, 12, 18, 23, 50).atZone(TimeConfig.KOREA).toInstant(), TimeConfig.KOREA);
	private final InMemoryQuotaStore store = new InMemoryQuotaStore();
	private final KakaoQuota quota = new KakaoQuota(new KakaoDailyLimitProperties(800, 200, 3000), store, clock);
	private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

	KakaoQuotaMetricsTest() {
		new KakaoQuotaMetrics(quota).bindTo(registry);
	}

	@Test
	void 기능별_사용량과_상한을_보여준다() {
		quota.tryAcquire(Use.TRAVEL_TIME, 30);
		quota.tryAcquire(Use.ROUTE, 1);

		assertThat(gauge("used", Use.TRAVEL_TIME)).isEqualTo(30);
		assertThat(gauge("used", Use.ROUTE)).isEqualTo(1);
		assertThat(gauge("used", Use.TAXI_FARE)).isZero();
		assertThat(gauge("limit", Use.TRAVEL_TIME)).isEqualTo(800);
		assertThat(gauge("limit", Use.TAXI_FARE)).isEqualTo(3000);
	}

	@Test
	void 날짜가_바뀌면_사용량이_0으로_돌아간다() {
		quota.tryAcquire(Use.ROUTE, 5);

		clock.advance(Duration.ofMinutes(10));

		assertThat(gauge("used", Use.ROUTE)).isZero();
	}

	@Test
	void 사용량을_확인할_수_없으면_0이_아니라_값_없음이다() {
		store.setDown(true);

		assertThat(gauge("used", Use.ROUTE)).isNaN();
	}

	private double gauge(String name, Use use) {
		return registry.get("hoesikday.kakao.quota." + name).tag("use", use.name()).gauge().value();
	}
}
