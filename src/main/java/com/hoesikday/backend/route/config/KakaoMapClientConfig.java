package com.hoesikday.backend.route.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({KakaoMapProperties.class, KakaoTransitLimitProperties.class})
public class KakaoMapClientConfig {

	/**
	 * 카카오맵 API 전용 RestClient. 행안부 클라이언트와 같은 이유로 시간 제한을 둔다:
	 * 카카오가 느릴 때 우리 서버의 요청 스레드가 함께 묶이지 않게.
	 */
	@Bean
	public RestClient kakaoMapRestClient(KakaoMapProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(properties.connectTimeout());
		requestFactory.setReadTimeout(properties.readTimeout());
		return RestClient.builder()
			.baseUrl(properties.baseUrl())
			.requestFactory(requestFactory)
			.build();
	}
}
