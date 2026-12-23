package com.hoesikday.backend.transit.kric;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 국가철도공단 철도산업정보센터(KRIC) Open API 설정.
 * 빠르게 연달아 호출하면 JSON 대신 GIF 오류 페이지가 오므로 requestInterval만큼 간격을 두고 maxAttempts까지 재시도
 */
@ConfigurationProperties(prefix = "kric.api")
public record KricApiProperties(
	String baseUrl,
	String serviceKey,
	Duration connectTimeout,
	Duration readTimeout,
	Duration requestInterval,
	int maxAttempts
) {
}
