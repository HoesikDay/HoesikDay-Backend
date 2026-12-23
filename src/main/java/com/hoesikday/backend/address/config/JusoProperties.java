package com.hoesikday.backend.address.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 승인키가 비어 있으면 호출 시 503. readTimeout은 사용자가 입력할 때마다 호출하므로 짧게 설정 */
@ConfigurationProperties(prefix = "juso")
public record JusoProperties(
	String baseUrl,
	String searchKey,
	String coordKey,
	Duration connectTimeout,
	Duration readTimeout
) {
}
