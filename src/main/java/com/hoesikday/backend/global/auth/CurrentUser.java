package com.hoesikday.backend.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 현재 사용자 ID({@code Long})를 넣는다.
 * <pre>{@code public ApiResponse<MyInfoResponse> me(@CurrentUser Long userId)}</pre>
 * 인증이 필요한 API에서만 쓴다. 인증 없이 호출되면 401이다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUser {
}
