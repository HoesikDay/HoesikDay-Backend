package com.hoesikday.backend.global.auth;

/** 기기 토큰으로 인증된 사용자 (SecurityContext의 principal) */
public record AuthenticatedUser(Long userId) {
}
