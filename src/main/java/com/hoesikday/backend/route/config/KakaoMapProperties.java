package com.hoesikday.backend.route.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * restApiKey는 .env의 KAKAO_REST_API_KEY (어드민 키 아님), 비어 있으면 호출 시 503.
 * readTimeout은 사용자가 화면을 열 때 호출하므로 짧게 설정
 */
@ConfigurationProperties(prefix = "kakao-map")
public record KakaoMapProperties(
	String baseUrl,
	String restApiKey,
	Duration connectTimeout,
	Duration readTimeout
) {
}
