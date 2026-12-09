package com.hoesikday.backend.push.client;

/**
 * 알림을 보낼 브라우저 구독 하나.
 *
 * @param endpoint 푸시 서버 주소 (브라우저 회사가 정한다)
 * @param p256dh   브라우저 공개키 (base64url)
 * @param auth     브라우저 auth 비밀 (base64url)
 */
public record PushTarget(String endpoint, String p256dh, String auth) {
}
