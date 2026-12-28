package com.hoesikday.backend.transit.kric;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(KricApiProperties.class)
public class KricClientConfig {

	/** 서비스 키에 $와 /가 들어 있어 엄격한 인코딩 필요 */
	@Bean
	public RestClient kricRestClient(KricApiProperties properties) {
		return builder(properties).build();
	}

	/** 테스트에서 가짜 서버를 붙일 수 있도록 빌더 분리 */
	public static RestClient.Builder builder(KricApiProperties properties) {
		return RestClients.strictlyEncodedBuilder(properties.baseUrl(), properties.connectTimeout(),
			properties.readTimeout());
	}
}
