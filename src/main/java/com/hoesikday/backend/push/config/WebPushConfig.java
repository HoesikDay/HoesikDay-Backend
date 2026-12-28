package com.hoesikday.backend.push.config;

import com.hoesikday.backend.global.client.RestClients;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(WebPushProperties.class)
public class WebPushConfig {

	/** 구독마다 주소가 달라 base URL 미설정 */
	@Bean
	public RestClient webPushRestClient(WebPushProperties properties) {
		return RestClients.builder(properties.connectTimeout(), properties.readTimeout()).build();
	}
}
