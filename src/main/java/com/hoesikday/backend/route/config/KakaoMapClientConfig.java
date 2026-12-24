package com.hoesikday.backend.route.config;

import com.hoesikday.backend.global.client.RestClients;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({KakaoMapProperties.class, KakaoMobilityProperties.class,
	KakaoDailyLimitProperties.class})
public class KakaoMapClientConfig {

	@Bean
	public RestClient kakaoMapRestClient(KakaoMapProperties properties, ObservationRegistry observationRegistry) {
		return RestClients.create(properties.baseUrl(), properties.connectTimeout(), properties.readTimeout(),
			observationRegistry);
	}

	/** 카카오모빌리티는 카카오맵과 주소가 달라 별도로 생성 */
	@Bean
	public RestClient kakaoMobilityRestClient(KakaoMobilityProperties properties,
		ObservationRegistry observationRegistry) {
		return RestClients.create(properties.baseUrl(), properties.connectTimeout(), properties.readTimeout(),
			observationRegistry);
	}
}
