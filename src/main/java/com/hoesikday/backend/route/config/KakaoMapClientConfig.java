package com.hoesikday.backend.route.config;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({KakaoMapProperties.class, KakaoMobilityProperties.class,
	KakaoDailyLimitProperties.class})
public class KakaoMapClientConfig {

	/** 카카오맵 API 전용 RestClient */
	@Bean
	public RestClient kakaoMapRestClient(KakaoMapProperties properties) {
		return RestClients.create(properties.baseUrl(), properties.connectTimeout(), properties.readTimeout());
	}

	/** 카카오모빌리티 길찾기 API 전용 RestClient (주소가 카카오맵과 다르다) */
	@Bean
	public RestClient kakaoMobilityRestClient(KakaoMobilityProperties properties) {
		return RestClients.create(properties.baseUrl(), properties.connectTimeout(), properties.readTimeout());
	}
}
