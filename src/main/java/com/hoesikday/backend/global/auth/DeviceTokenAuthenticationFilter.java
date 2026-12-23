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
 * Authorization 헤더의 기기 토큰으로 사용자 식별.
 * 인증 없이 열린 API도 있어 토큰이 틀려도 여기서 막지 않고, 접근 차단은 SecurityConfig에서 처리.
 * 빈으로 등록하면 서블릿 필터로도 등록되어 요청마다 두 번 실행되므로 빈 등록 제외
 */
@RequiredArgsConstructor
public class DeviceTokenAuthenticationFilter extends OncePerRequestFilter {

	/** 쓸 수 없는 토큰을 보냈다는 표시 (request attribute), 401 응답에서 토큰 재발급 안내에 사용 */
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

	/** 인증 방식 이름은 대소문자 구분 없음 (RFC 7235), 토큰이 없으면 null */
	private static String bearerToken(HttpServletRequest request) {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
			return null;
		}
		String token = header.substring(BEARER_PREFIX.length()).strip();
		return token.isEmpty() ? null : token;
	}
}
