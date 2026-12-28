package com.hoesikday.backend.address.config;

import com.hoesikday.backend.global.client.RestClients;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(JusoProperties.class)
public class JusoClientConfig {

	@Bean
	public RestClient jusoRestClient(JusoProperties properties, ObservationRegistry observationRegistry) {
		return RestClients.create(properties.baseUrl(), properties.connectTimeout(), properties.readTimeout(),
			observationRegistry);
	}
}
