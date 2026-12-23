package com.hoesikday.backend.push.client;

/** 알림을 보낼 브라우저 구독. endpoint는 푸시 서버 주소, p256dh는 브라우저 공개키, auth는 인증 비밀 (모두 base64url) */
public record PushTarget(String endpoint, String p256dh, String auth) {
}
