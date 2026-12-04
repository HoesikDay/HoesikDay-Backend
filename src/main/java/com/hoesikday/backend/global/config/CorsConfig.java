package com.hoesikday.backend.global.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 프론트(다른 주소)에서 브라우저로 API를 호출할 수 있게 한다.
 * <p>
 * Spring Security의 cors()가 이 설정을 쓴다. Security 필터에서 처리해야 브라우저의 사전 요청(OPTIONS, 토큰 없음)이
 * 인증 검사에 막히지 않는다.
 */
@Configuration
@EnableConfigurationProperties(CorsProperties.class)
public class CorsConfig {

	@Bean
	public CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(properties.allowedOrigins());
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
		// 토큰은 쿠키가 아니라 Authorization 헤더로 보내므로 쿠키 전송(credentials)은 허용하지 않는다
		config.setAllowCredentials(false);
		// 사전 요청 결과를 브라우저가 1시간 기억해 같은 요청마다 OPTIONS를 다시 보내지 않게 한다
		config.setMaxAge(Duration.ofHours(1));

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);
		return source;
	}
}
