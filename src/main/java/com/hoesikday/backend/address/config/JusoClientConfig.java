package com.hoesikday.backend.address.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(JusoProperties.class)
public class JusoClientConfig {

	/**
	 * 행안부 API 전용 RestClient. 시간 제한을 두지 않으면 행안부가 느릴 때 우리 서버의 요청 스레드가 함께 묶인다.
	 * Spring Boot 4는 RestClient.Builder 자동 설정이 별도 모듈(spring-boot-starter-restclient)이라 직접 만든다.
	 * 응답 JSON은 RestClient 기본 변환기(Jackson)가 읽는다.
	 */
	@Bean
	public RestClient jusoRestClient(JusoProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(properties.connectTimeout());
		requestFactory.setReadTimeout(properties.readTimeout());
		return RestClient.builder()
			.baseUrl(properties.baseUrl())
			.requestFactory(requestFactory)
			.build();
	}
}
