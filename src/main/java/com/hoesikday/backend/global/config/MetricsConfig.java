package com.hoesikday.backend.global.config;

import io.micrometer.core.instrument.config.MeterFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Prometheus로 수집하는 지표 설정 */
@Configuration(proxyBeanMethods = false)
public class MetricsConfig {

	static final String SSE_URI = "/api/rooms/{roomId}/events";

	/** SSE는 연결이 끝날 때까지가 응답 시간으로 기록되어 p95를 왜곡하므로 제외 */
	@Bean
	MeterFilter excludeSseResponseTime() {
		return MeterFilter.deny(id -> "http.server.requests".equals(id.getName()) && SSE_URI.equals(id.getTag("uri")));
	}
}
