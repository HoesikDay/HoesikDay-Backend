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
		// 인증 없이 열린 API에 @CurrentUser를 잘못 쓴 경우, null 대신 401로 오류 노출
		throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
	}
}
