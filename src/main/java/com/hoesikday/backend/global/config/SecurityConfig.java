package com.hoesikday.backend.global.config;

import com.hoesikday.backend.global.auth.DeviceTokenAuthenticationFilter;
import com.hoesikday.backend.global.auth.JsonAuthenticationEntryPoint;
import com.hoesikday.backend.user.service.DeviceTokenService;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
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
 * 막는 것을 잊는 일이 없도록 인증 없이 열린 API만 하나씩 등록하고, 나머지는 모두 인증 필요
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	/**
	 * 관리용 포트(management.server.port)의 상태·지표 조회. Prometheus가 토큰 없이 수집하므로 외부에 열지 않는 포트에서만 허용.
	 * EndpointRequest는 관리용 포트의 요청에만 일치하므로 API 포트의 /actuator는 아래 규칙대로 인증 필요
	 */
	@Bean
	@Order(1)
	public SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http) throws Exception {
		http
			.securityMatcher(EndpointRequest.toAnyEndpoint())
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
		return http.build();
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, DeviceTokenService deviceTokenService,
		JsonAuthenticationEntryPoint authenticationEntryPoint) throws Exception {
		http
			// 쿠키 세션 대신 헤더로 토큰을 보내므로 CSRF 대상 아님
			// CorsConfigurationSource 빈이 있으면 자동으로 켜지지만,
			// 빈 타입이 바뀌면 조용히 꺼지므로 명시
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
				// SSE 연결이 끝날 때 등의 비동기 재디스패치. 처음 요청에서 이미 인증을 통과했고
				// 토큰 필터는 다시 실행되지 않아 인증 정보가 비어 있으므로, 열어 두지 않으면
				// 응답을 보낸 뒤 Access Denied로 ERROR 로그 발생
				.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
				// 사용자 생성(토큰 발급)
				.requestMatchers(HttpMethod.POST, "/api/users").permitAll()
				// 역 검색
				.requestMatchers(HttpMethod.GET, "/api/stations").permitAll()
				// 주소 검색 (처음 쓰는 방장은 토큰 없이 회사 주소 검색)
				.requestMatchers(HttpMethod.GET, "/api/addresses").permitAll()
				// 가까운 역 미리보기
				.requestMatchers(HttpMethod.GET, "/api/addresses/nearest-station").permitAll()
				// 초대 미리보기 (처음 들어온 사람은 토큰 없음), 참여(POST)는 토큰 필요
				.requestMatchers(HttpMethod.GET, "/api/rooms/invite/*").permitAll()
				// 회식 만들기 단계의 처음 쓰는 방장은 토큰 없음.
				// 공휴일과 방 없는 가게 검색은 사용자 정보가 없는 공개 데이터
				.requestMatchers(HttpMethod.GET, "/api/holidays").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/restaurants").permitAll()
				// Swagger
				.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
				// 컨트롤러 밖 오류의 응답 경로
				.requestMatchers("/error").permitAll()
				.anyRequest().authenticated());

		return http.build();
	}
}
