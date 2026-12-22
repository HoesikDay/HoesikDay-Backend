package com.hoesikday.backend.transit.kric;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(KricApiProperties.class)
public class KricClientConfig {

	/** KRIC API 전용 RestClient. 서비스 키가 {@code $2a$10$...} 모양이라 {@code $ /}가 들어 있어 엄격하게 인코딩한다 */
	@Bean
	public RestClient kricRestClient(KricApiProperties properties) {
		return builder(properties).build();
	}

	/** 테스트에서 가짜 서버(MockRestServiceServer)를 붙일 수 있게 빌더를 따로 만든다 */
	public static RestClient.Builder builder(KricApiProperties properties) {
		return RestClients.strictlyEncodedBuilder(properties.baseUrl(), properties.connectTimeout(),
			properties.readTimeout());
	}
}
