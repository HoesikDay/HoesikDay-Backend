package com.hoesikday.backend.transit.kric;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 국가철도공단 철도산업정보센터(KRIC) Open API 설정 ({@code kric.api.*}).
 *
 * @param baseUrl         API 주소 (테스트에서 가짜 서버로 바꾼다)
 * @param serviceKey      서비스 키 (.env의 KRIC_API_KEY). 노선정보·환승정보·시각표가 같은 키를 쓴다
 * @param connectTimeout  연결 제한 시간
 * @param readTimeout     응답 제한 시간
 * @param requestInterval 호출 사이 간격. 빠르게 연달아 부르면 JSON 대신 GIF 오류 페이지가 온다
 * @param maxAttempts     한 요청을 몇 번까지 시도할지 (GIF 오류 페이지·연결 실패일 때 다시 시도한다)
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
