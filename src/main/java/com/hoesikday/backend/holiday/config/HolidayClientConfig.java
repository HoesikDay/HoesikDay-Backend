package com.hoesikday.backend.holiday.config;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(HolidayApiProperties.class)
public class HolidayClientConfig {

	/** 특일정보 API 전용 RestClient. 공공데이터포털 인증키에 {@code + / =}가 들어 있어 엄격하게 인코딩한다 */
	@Bean
	public RestClient holidayRestClient(HolidayApiProperties properties) {
		return builder(properties).build();
	}

	/** 테스트에서 가짜 서버(MockRestServiceServer)를 붙일 수 있게 빌더를 따로 만든다 */
	public static RestClient.Builder builder(HolidayApiProperties properties) {
		return RestClients.strictlyEncodedBuilder(properties.baseUrl(), properties.connectTimeout(),
			properties.readTimeout());
	}
}
