package com.hoesikday.backend.route.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 별도 키 없이 KakaoMapProperties의 REST API 키 사용.
 * readTimeout은 사용자가 화면을 열 때 호출하므로 짧게 설정
 */
@ConfigurationProperties(prefix = "kakao-mobility")
public record KakaoMobilityProperties(
	String baseUrl,
	Duration connectTimeout,
	Duration readTimeout
) {
}
