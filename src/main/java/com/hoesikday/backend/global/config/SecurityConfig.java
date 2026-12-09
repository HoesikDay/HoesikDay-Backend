package com.hoesikday.backend.global.config;

import com.hoesikday.backend.global.auth.DeviceTokenAuthenticationFilter;
import com.hoesikday.backend.global.auth.JsonAuthenticationEntryPoint;
import com.hoesikday.backend.user.service.DeviceTokenService;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 기기 토큰 인증과 접근 규칙.
 * 인증 없이 열린 API를 여기 하나씩 적고, 나머지는 모두 인증이 필요하다.
 * 새 API를 만들 때 열어 두는 것을 잊으면 401이 나서 바로 드러나고, 반대로 막는 것을 잊는 일은 없다.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, DeviceTokenService deviceTokenService,
		JsonAuthenticationEntryPoint authenticationEntryPoint) throws Exception {
		http
			// 쿠키 세션을 쓰지 않고 헤더로 토큰을 보내므로 CSRF 공격 대상이 아니다
			// CorsConfig의 CorsConfigurationSource를 쓴다. Security 7은 이 빈이 있으면 자동으로 켜지만,
			// 빈 타입이 바뀌면 조용히 꺼지므로 명시한다
			.cors(Customizer.withDefaults())
			.csrf(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.addFilterBefore(new DeviceTokenAuthenticationFilter(deviceTokenService),
				UsernamePasswordAuthenticationFilter.class)
			.exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(authenticationEntryPoint))
			.authorizeHttpRequests(auth -> auth
				// 비동기 재디스패치 (SSE 연결이 끝날 때 등). 처음 요청(REQUEST)에서 이미 인증·인가를 통과했다.
				// 토큰 필터(OncePerRequestFilter)는 재디스패치에서 다시 돌지 않아 인증 정보가 비어 있으므로, 열어 두지 않으면
				// 응답을 이미 보낸 뒤에 Access Denied가 나서 ERROR 로그가 남는다
				.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
				// 사용자 생성(토큰 발급)
				.requestMatchers(HttpMethod.POST, "/api/users").permitAll()
				// 역 검색
				.requestMatchers(HttpMethod.GET, "/api/stations").permitAll()
				// 주소 검색 (방장은 회식을 만들 때 토큰 없이 회사 주소를 검색한다)
				.requestMatchers(HttpMethod.GET, "/api/addresses").permitAll()
				// 고른 주소의 가까운 역 미리보기 (주소 검색과 같이 토큰 없이)
				.requestMatchers(HttpMethod.GET, "/api/addresses/nearest-station").permitAll()
				// 초대 미리보기 (초대 링크로 처음 들어온 사람은 토큰이 없다). 참여(POST)는 토큰이 필요하다
				.requestMatchers(HttpMethod.GET, "/api/rooms/invite/*").permitAll()
				// 회식 만들기 단계: 처음 쓰는 방장은 사용자를 만들기 전이라 토큰이 없다.
				// 공휴일(달력)과 방 없는 가게 검색은 공개 데이터라 사용자 정보가 없다
				.requestMatchers(HttpMethod.GET, "/api/holidays").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/restaurants").permitAll()
				// Swagger
				.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
				// 오류 응답 경로 (컨트롤러 밖 오류를 Spring Boot가 /error로 보낸다)
				.requestMatchers("/error").permitAll()
				.anyRequest().authenticated());

		return http.build();
	}
}
