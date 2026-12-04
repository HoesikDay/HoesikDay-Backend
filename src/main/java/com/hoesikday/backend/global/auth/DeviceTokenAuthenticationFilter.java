package com.hoesikday.backend.global.auth;

import com.hoesikday.backend.user.service.DeviceTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code Authorization: Bearer <기기 토큰>}으로 요청한 사용자를 식별한다.
 * <p>
 * 토큰이 없거나 틀려도 여기서 요청을 막지 않는다. 인증 없이 열린 API(역 검색 등)는 그대로 쓸 수 있어야 하고,
 * 인증이 필요한 API는 접근 규칙(SecurityConfig)이 401로 막는다.
 * 토큰이 틀린 경우에는 표시를 남겨 401 응답에서 "토큰을 다시 받아야 한다"는 것을 알려준다.
 * <p>
 * Spring 빈으로 등록하지 않는다. 빈으로 등록하면 Spring Boot가 서블릿 필터로도 등록해 요청마다 두 번 실행된다.
 */
@RequiredArgsConstructor
public class DeviceTokenAuthenticationFilter extends OncePerRequestFilter {

	/** 토큰은 보냈지만 쓸 수 없는 토큰이었다는 표시 (request attribute) */
	public static final String INVALID_TOKEN_ATTRIBUTE = DeviceTokenAuthenticationFilter.class.getName() + ".INVALID";

	private static final String BEARER_PREFIX = "Bearer ";

	private final DeviceTokenService deviceTokenService;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws ServletException, IOException {
		String token = bearerToken(request);
		if (token != null) {
			deviceTokenService.authenticate(token).ifPresentOrElse(
				userId -> authenticate(userId),
				() -> request.setAttribute(INVALID_TOKEN_ATTRIBUTE, true));
		}
		chain.doFilter(request, response);
	}

	private static void authenticate(Long userId) {
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(
			UsernamePasswordAuthenticationToken.authenticated(new AuthenticatedUser(userId), null, List.of()));
		SecurityContextHolder.setContext(context);
	}

	/** Authorization 헤더의 Bearer 토큰. 인증 방식 이름은 대소문자를 구분하지 않는다 (RFC 7235). 없으면 null */
	private static String bearerToken(HttpServletRequest request) {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
			return null;
		}
		String token = header.substring(BEARER_PREFIX.length()).strip();
		return token.isEmpty() ? null : token;
	}
}
