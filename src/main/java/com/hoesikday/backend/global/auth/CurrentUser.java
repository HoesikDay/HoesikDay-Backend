package com.hoesikday.backend.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 현재 사용자 ID({@code Long})를 넣는다.
 * <pre>{@code public ApiResponse<MyInfoResponse> me(@CurrentUser Long userId)}</pre>
 * 기본은 인증이 필요한 API에서 쓴다. 인증 없이 호출되면 401이다.
 * <p>
 * 인증 없이 열어 둔 API에서 "토큰이 있으면 누구인지 알고 싶을 때"(초대 미리보기 등)는
 * {@code @CurrentUser(required = false) Long userId}로 쓴다. 토큰이 없거나 틀리면 null이 들어간다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUser {

	/** false면 인증되지 않았을 때 401 대신 null을 넣는다 */
	boolean required() default true;
}
