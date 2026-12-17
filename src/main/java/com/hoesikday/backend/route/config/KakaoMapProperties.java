package com.hoesikday.backend.route.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오맵 REST API 설정 ({@code kakao-map.*}). 확정 탭 가는 길(대중교통 경로 조회)에 쓴다.
 *
 * @param baseUrl        API 주소 (테스트에서 가짜 서버로 바꾼다)
 * @param restApiKey     REST API 키 (.env의 KAKAO_REST_API_KEY. 어드민 키가 아니다). 비어 있으면 가는 길 조회 시 503
 * @param connectTimeout 연결 제한 시간
 * @param readTimeout    응답 제한 시간. 사용자가 화면을 열 때 부르므로 짧게 둔다
 */
@ConfigurationProperties(prefix = "kakao-map")
public record KakaoMapProperties(
	String baseUrl,
	String restApiKey,
	Duration connectTimeout,
	Duration readTimeout
) {
}
