package com.hoesikday.backend.global.client;

import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * 외부 API용 RestClient 빌더.
 * <p>
 * 시간 제한을 두지 않으면 외부 API가 느릴 때 우리 서버의 요청 스레드가 함께 묶인다. 그래서 모든 외부 호출은 연결·읽기 시간 제한을 둔다.
 * Spring Boot 4는 RestClient.Builder 자동 설정이 별도 모듈(spring-boot-starter-restclient)이라 직접 만든다.
 */
public final class RestClients {

	private RestClients() {
	}

	/** 시간 제한만 둔 빌더 (테스트에서 가짜 서버를 붙이거나, 주소가 요청마다 다를 때) */
	public static RestClient.Builder builder(Duration connectTimeout, Duration readTimeout) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(connectTimeout);
		requestFactory.setReadTimeout(readTimeout);
		return RestClient.builder().requestFactory(requestFactory);
	}

	/** 기본 주소와 시간 제한을 둔 RestClient */
	public static RestClient create(String baseUrl, Duration connectTimeout, Duration readTimeout) {
		return builder(connectTimeout, readTimeout).baseUrl(baseUrl).build();
	}

	/**
	 * {@code {변수}}로 넣은 쿼리 값을 엄격하게 인코딩하는 빌더 (인증키에 {@code + / = $}가 들어 있는 공공 API용).
	 * <p>
	 * 기본 방식(URI_COMPONENT)은 쿼리 값의 {@code +}를 그대로 둬서 서버가 공백으로 읽고 키를 거절한다.
	 * TEMPLATE_AND_VALUES는 {@code +}를 {@code %2B}, {@code $}를 {@code %24}, {@code /}를 {@code %2F}로 보낸다.
	 */
	public static RestClient.Builder strictlyEncodedBuilder(String baseUrl, Duration connectTimeout,
		Duration readTimeout) {
		DefaultUriBuilderFactory uriBuilderFactory = new DefaultUriBuilderFactory(baseUrl);
		uriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.TEMPLATE_AND_VALUES);
		return builder(connectTimeout, readTimeout).uriBuilderFactory(uriBuilderFactory);
	}
}
