package com.hoesikday.backend.route.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오모빌리티 길찾기 API 설정 ({@code kakao-mobility.*}). 확정 탭 택시비(미래 운행 정보 길찾기)에 쓴다.
 * 키는 따로 없다: 카카오 디벨로퍼스 앱의 REST API 키({@link KakaoMapProperties#restApiKey()})를 그대로 쓴다.
 *
 * @param baseUrl        API 주소 (테스트에서 가짜 서버로 바꾼다)
 * @param connectTimeout 연결 제한 시간
 * @param readTimeout    응답 제한 시간. 가는 길 화면을 열 때 부르므로 짧게 둔다
 */
@ConfigurationProperties(prefix = "kakao-mobility")
public record KakaoMobilityProperties(
	String baseUrl,
	Duration connectTimeout,
	Duration readTimeout
) {
}
