package com.hoesikday.backend.global.auth;

import com.hoesikday.backend.global.exception.BusinessException;
import com.hoesikday.backend.global.exception.CommonErrorCode;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** {@link CurrentUser} 파라미터에 SecurityContext의 사용자 ID를 넣는다. */
public class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {

	@Override
	public boolean supportsParameter(MethodParameter parameter) {
		return parameter.hasParameterAnnotation(CurrentUser.class)
			&& Long.class.equals(parameter.getParameterType());
	}

	@Override
	public Long resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
		NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
			return user.userId();
		}
		CurrentUser annotation = parameter.getParameterAnnotation(CurrentUser.class);
		if (annotation != null && !annotation.required()) {
			return null;
		}
		// 접근 규칙에서 인증 없이 열어 둔 API에 @CurrentUser를 쓴 경우: 조용히 null을 넣지 않고 401로 드러낸다
		throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
	}
}
