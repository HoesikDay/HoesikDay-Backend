package com.hoesikday.backend.route.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.route.config.KakaoDailyLimitProperties;
import com.hoesikday.backend.route.service.KakaoQuota.Use;
import com.hoesikday.backend.support.InMemoryQuotaStore;
import com.hoesikday.backend.support.MutableClock;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class KakaoQuotaTest {

	/** 2026-12-18 23:50 (한국 시간) */
	private final MutableClock clock = new MutableClock(
		LocalDateTime.of(2026, 12, 18, 23, 50).atZone(TimeConfig.KOREA).toInstant(), TimeConfig.KOREA);

	private final InMemoryQuotaStore store = new InMemoryQuotaStore();
	private final KakaoQuota quota = new KakaoQuota(new KakaoDailyLimitProperties(10, 3, 0), store, clock);

	@Test
	void 상한까지는_가져가고_넘으면_막는다() {
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 6)).isTrue();
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 4)).isTrue();
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 1)).isFalse();
		assertThat(quota.used(Use.TRAVEL_TIME)).hasValue(10);
	}

	@Test
	void 모자라면_하나도_가져가지_않는다() {
		quota.tryAcquire(Use.TRAVEL_TIME, 8);

		// 3건이 필요한데 2건만 남았으면 일부도 사용하지 않음
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 3)).isFalse();
		assertThat(quota.used(Use.TRAVEL_TIME)).hasValue(8);
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 2)).isTrue();
	}

	@Test
	void 이동_시간이_한도를_다_써도_가는_길_몫은_남는다() {
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 10)).isTrue();
		assertThat(quota.tryAcquire(Use.TRAVEL_TIME, 1)).isFalse();

		assertThat(quota.tryAcquire(Use.ROUTE, 3)).isTrue();
		assertThat(quota.tryAcquire(Use.ROUTE, 1)).isFalse();
	}

	@Test
	void 한국_날짜가_바뀌면_0부터_다시_센다() {
		quota.tryAcquire(Use.ROUTE, 3);
		assertThat(quota.tryAcquire(Use.ROUTE, 1)).isFalse();

		clock.advance(Duration.ofMinutes(10));

		assertThat(quota.used(Use.ROUTE)).hasValue(0);
		assertThat(quota.tryAcquire(Use.ROUTE, 1)).isTrue();
	}

	@Test
	void 부를_것이_없으면_한도와_상관없이_통과한다() {
		quota.tryAcquire(Use.ROUTE, 3);

		assertThat(quota.tryAcquire(Use.ROUTE, 0)).isTrue();
	}

	@Test
	void 서버가_여러_대여도_합쳐서_센다() {
		KakaoQuota otherServer = new KakaoQuota(new KakaoDailyLimitProperties(10, 3, 0), store, clock);
		quota.tryAcquire(Use.TRAVEL_TIME, 6);

		assertThat(otherServer.tryAcquire(Use.TRAVEL_TIME, 5)).isFalse();
		assertThat(otherServer.tryAcquire(Use.TRAVEL_TIME, 4)).isTrue();
		assertThat(quota.used(Use.TRAVEL_TIME)).hasValue(10);
	}

	@Test
	void 사용량을_확인할_수_없으면_막고_복구되면_다시_허용한다() {
		store.setDown(true);
		assertThat(quota.tryAcquire(Use.ROUTE, 1)).isFalse();
		assertThat(quota.used(Use.ROUTE)).isEmpty();

		store.setDown(false);
		assertThat(quota.tryAcquire(Use.ROUTE, 1)).isTrue();
	}
}
