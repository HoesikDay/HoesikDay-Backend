package com.hoesikday.backend.holiday.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 한국천문연구원 특일정보 API 설정 ({@code holiday.api.*}).
 *
 * @param baseUrl        API 주소 (테스트에서 가짜 서버로 바꾼다)
 * @param serviceKey     공공데이터포털 일반 인증키 (.env의 DATA_GO_KR_SERVICE_KEY). Encoding 키·Decoding 키 모두 된다.
 *                       비어 있으면 갱신을 건너뛴다
 * @param connectTimeout 연결 제한 시간
 * @param readTimeout    응답 제한 시간. 사용자 요청이 아니라 새벽 갱신에서 부르므로 넉넉히 둔다
 */
@ConfigurationProperties(prefix = "holiday.api")
public record HolidayApiProperties(
	String baseUrl,
	String serviceKey,
	Duration connectTimeout,
	Duration readTimeout
) {
}
