package com.hoesikday.backend.global.auth;

import com.hoesikday.backend.global.exception.CommonErrorCode;
import com.hoesikday.backend.global.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 인증이 필요한 API를 인증 없이 호출했을 때 401을 다른 오류와 같은 {@link ErrorResponse} 형식으로 응답한다.
 * Spring Security 필터에서 막히므로 GlobalExceptionHandler(컨트롤러 예외 처리)까지 오지 않아 여기서 직접 쓴다.
 */
@Component
@RequiredArgsConstructor
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

	static final String INVALID_TOKEN_MESSAGE = "유효하지 않은 토큰입니다. 사용자를 다시 만들어 토큰을 받아야 합니다.";

	private final JsonMapper jsonMapper;

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response,
		AuthenticationException authException) throws IOException {
		CommonErrorCode errorCode = CommonErrorCode.UNAUTHORIZED;
		boolean invalidToken = request.getAttribute(DeviceTokenAuthenticationFilter.INVALID_TOKEN_ATTRIBUTE) != null;
		ErrorResponse body = invalidToken
			? ErrorResponse.of(errorCode, INVALID_TOKEN_MESSAGE)
			: ErrorResponse.of(errorCode);

		response.setStatus(errorCode.getStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		jsonMapper.writeValue(response.getOutputStream(), body);
	}
}
