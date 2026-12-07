package com.hoesikday.backend.holiday.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

@Configuration
@EnableConfigurationProperties(HolidayApiProperties.class)
public class HolidayClientConfig {

	/**
	 * 특일정보 API 전용 RestClient.
	 * <p>
	 * 주소 인코딩을 TEMPLATE_AND_VALUES로 바꾼다. 공공데이터포털 인증키에는 {@code + / =}가 들어 있는데,
	 * 기본 방식(URI_COMPONENT)은 쿼리 값의 {@code +}를 그대로 둬서 서버가 공백으로 읽고 "등록되지 않은 키"로 거절한다.
	 * TEMPLATE_AND_VALUES는 {@code {변수}}로 넣은 값을 엄격하게 인코딩해 {@code +}를 {@code %2B}로 보낸다.
	 */
	@Bean
	public RestClient holidayRestClient(HolidayApiProperties properties) {
		return builder(properties).build();
	}

	/** 테스트에서 가짜 서버(MockRestServiceServer)를 붙일 수 있게 빌더를 따로 만든다 */
	public static RestClient.Builder builder(HolidayApiProperties properties) {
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
