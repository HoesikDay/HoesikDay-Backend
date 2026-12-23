package com.hoesikday.backend.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 현재 사용자 ID(Long)를 주입, 인증되지 않았으면 401.
 * 토큰이 선택인 API(초대 미리보기 등)는 required = false로 설정하고, 토큰이 없거나 틀리면 null
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUser {

	boolean required() default true;
}
