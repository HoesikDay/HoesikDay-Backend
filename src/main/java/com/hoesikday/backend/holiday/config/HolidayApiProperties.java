package com.hoesikday.backend.holiday.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * serviceKey는 .env의 DATA_GO_KR_SERVICE_KEY (Encoding·Decoding 키 모두 가능), 비어 있으면 갱신 생략.
 * readTimeout은 사용자 요청이 아닌 새벽 갱신에서 쓰므로 넉넉하게 설정
 */
@ConfigurationProperties(prefix = "holiday.api")
public record HolidayApiProperties(
	String baseUrl,
	String serviceKey,
	Duration connectTimeout,
	Duration readTimeout
) {
}
