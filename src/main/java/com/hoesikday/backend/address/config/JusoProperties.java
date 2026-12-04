package com.hoesikday.backend.address.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 행정안전부 도로명주소 API 설정 ({@code juso.*}).
 *
 * @param baseUrl        API 주소 (테스트에서 가짜 서버로 바꾼다)
 * @param searchKey      도로명주소 검색 API 승인키 (.env의 JUSO_SEARCH_API_KEY). 비어 있으면 검색 시 503
 * @param coordKey       좌표제공 API 승인키 (.env의 JUSO_COORD_API_KEY)
 * @param connectTimeout 연결 제한 시간
 * @param readTimeout    응답 제한 시간. 사용자가 입력할 때마다 부르므로 짧게 둔다
 */
@ConfigurationProperties(prefix = "juso")
public record JusoProperties(
	String baseUrl,
	String searchKey,
	String coordKey,
	Duration connectTimeout,
	Duration readTimeout
) {
}
