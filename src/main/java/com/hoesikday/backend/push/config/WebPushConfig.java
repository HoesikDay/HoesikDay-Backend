package com.hoesikday.backend.push.config;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(WebPushProperties.class)
public class WebPushConfig {

	/** 푸시 서버 전용 RestClient. 구독마다 주소가 달라서 base URL은 두지 않는다 */
	@Bean
	public RestClient webPushRestClient(WebPushProperties properties) {
		return RestClients.builder(properties.connectTimeout(), properties.readTimeout()).build();
	}
}
