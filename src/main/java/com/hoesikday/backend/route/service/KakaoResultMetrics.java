package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.service.KakaoQuota.Use;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * 카카오로 계산하려던 이동 시간·택시비가 카카오 값인지, 한도 초과·장애로 추정값이 됐는지 집계.
 * 확정된 회식의 이동 시간처럼 처음부터 카카오를 부르지 않는 추정은 제외
 */
@Component
public class KakaoResultMetrics {

	private static final String NAME = "hoesikday.kakao.results";

	private final MeterRegistry registry;

	public KakaoResultMetrics(MeterRegistry registry) {
		this.registry = registry;
		// 한 번도 없던 결과도 0으로 보이도록 미리 등록
		for (Use use : new Use[] {Use.TRAVEL_TIME, Use.TAXI_FARE}) {
			registry.counter(NAME, "use", use.name(), "source", "KAKAO");
			registry.counter(NAME, "use", use.name(), "source", "ESTIMATE");
		}
	}

	public void kakao(Use use) {
		registry.counter(NAME, "use", use.name(), "source", "KAKAO").increment();
	}

	public void estimate(Use use) {
		registry.counter(NAME, "use", use.name(), "source", "ESTIMATE").increment();
	}
}
