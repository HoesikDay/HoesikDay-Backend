package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.service.KakaoQuota.Use;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.OptionalInt;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 카카오 API의 오늘 사용량과 상한을 지표로 공개. 값은 Prometheus가 수집할 때마다 KakaoQuota에서 조회 */
@Component
@RequiredArgsConstructor
public class KakaoQuotaMetrics implements MeterBinder {

	private final KakaoQuota quota;

	@Override
	public void bindTo(MeterRegistry registry) {
		for (Use use : Use.values()) {
			Gauge.builder("hoesikday.kakao.quota.used", quota, q -> used(q, use))
				.description("카카오 API 오늘 사용 건수")
				.tag("use", use.name())
				.register(registry);
			Gauge.builder("hoesikday.kakao.quota.limit", quota, q -> q.limit(use))
				.description("카카오 API 하루 상한 건수")
				.tag("use", use.name())
				.register(registry);
		}
	}

	/** 확인할 수 없으면 0과 구분되도록 값 없음(NaN)으로 표시 */
	private static double used(KakaoQuota quota, Use use) {
		OptionalInt used = quota.used(use);
		return used.isPresent() ? used.getAsInt() : Double.NaN;
	}
}
