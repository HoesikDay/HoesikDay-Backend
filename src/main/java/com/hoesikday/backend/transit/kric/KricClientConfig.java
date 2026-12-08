package com.hoesikday.backend.transit.kric;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

@Configuration
@EnableConfigurationProperties(KricApiProperties.class)
public class KricClientConfig {

	/**
	 * KRIC API 전용 RestClient.
	 * <p>
	 * 서비스 키는 {@code $2a$10$...} 모양이라 {@code $ /}가 들어 있다. 주소 인코딩을 TEMPLATE_AND_VALUES로 바꿔
	 * {@code {변수}}로 넣은 키를 엄격하게 인코딩한다 ({@code $} → {@code %24}, {@code /} → {@code %2F}).
	 */
	@Bean
	public RestClient kricRestClient(KricApiProperties properties) {
		return builder(properties).build();
	}

	/** 테스트에서 가짜 서버(MockRestServiceServer)를 붙일 수 있게 빌더를 따로 만든다 */
	public static RestClient.Builder builder(KricApiProperties properties) {
		DefaultUriBuilderFactory uriBuilderFactory = new DefaultUriBuilderFactory(properties.baseUrl());
		uriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.TEMPLATE_AND_VALUES);
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(properties.connectTimeout());
		requestFactory.setReadTimeout(properties.readTimeout());
		return RestClient.builder()
			.uriBuilderFactory(uriBuilderFactory)
			.requestFactory(requestFactory);
	}
}
