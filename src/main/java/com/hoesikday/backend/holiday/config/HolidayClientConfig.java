package com.hoesikday.backend.holiday.config;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(HolidayApiProperties.class)
public class HolidayClientConfig {

	/** 공공데이터포털 인증키에 + / = 가 들어 있어 엄격하게 인코딩 */
	@Bean
	public RestClient holidayRestClient(HolidayApiProperties properties) {
		return builder(properties).build();
	}

	/** 테스트에서 가짜 서버를 붙일 수 있도록 빌더 분리 */
	public static RestClient.Builder builder(HolidayApiProperties properties) {
		return RestClients.strictlyEncodedBuilder(properties.baseUrl(), properties.connectTimeout(),
			properties.readTimeout());
	}
}
