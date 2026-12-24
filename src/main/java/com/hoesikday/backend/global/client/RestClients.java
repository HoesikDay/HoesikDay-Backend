package com.hoesikday.backend.global.client;

import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * 외부 API용 RestClient 생성. 외부 API가 느릴 때 요청 스레드가 묶이지 않도록 연결·읽기 시간 제한 필수.
 * Spring Boot 4는 RestClient.Builder 자동 설정이 별도 모듈이라 직접 생성
 */
public final class RestClients {

	private RestClients() {
	}

	/** 테스트에서 가짜 서버를 붙이거나, 주소가 요청마다 다를 때 사용 */
	public static RestClient.Builder builder(Duration connectTimeout, Duration readTimeout) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(connectTimeout);
		requestFactory.setReadTimeout(readTimeout);
		return RestClient.builder().requestFactory(requestFactory);
	}

	public static RestClient create(String baseUrl, Duration connectTimeout, Duration readTimeout) {
		return builder(connectTimeout, readTimeout).baseUrl(baseUrl).build();
	}

	/**
	 * 인증키에 + / = $ 가 들어 있는 공공 API용 빌더.
	 * 기본 방식은 쿼리 값의 +를 그대로 보내 서버가 공백으로 읽고 키를 거절하므로, 값까지 엄격하게 인코딩
	 */
	public static RestClient.Builder strictlyEncodedBuilder(String baseUrl, Duration connectTimeout,
		Duration readTimeout) {
		DefaultUriBuilderFactory uriBuilderFactory = new DefaultUriBuilderFactory(baseUrl);
		uriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.TEMPLATE_AND_VALUES);
		return builder(connectTimeout, readTimeout).uriBuilderFactory(uriBuilderFactory);
	}
}
