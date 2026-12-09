package com.hoesikday.backend.push.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * 웹 푸시 설정 ({@code web-push.*}).
 *
 * @param publicKey      VAPID 공개키 (.env의 VAPID_PUBLIC_KEY, base64url). 프론트가 브라우저 구독을 만들 때도 쓴다
 * @param privateKey     VAPID 개인키 (.env의 VAPID_PRIVATE_KEY, base64url)
 * @param subject        푸시 서버가 연락할 주소 (.env의 VAPID_SUBJECT, 예: mailto:team@example.com)
 * @param connectTimeout 푸시 서버 연결 제한 시간
 * @param readTimeout    푸시 서버 응답 제한 시간
 * @param ttl            브라우저가 꺼져 있을 때 푸시 서버가 알림을 들고 있을 시간
 */
@ConfigurationProperties(prefix = "web-push")
public record WebPushProperties(
	String publicKey,
	String privateKey,
	String subject,
	Duration connectTimeout,
	Duration readTimeout,
	Duration ttl
) {

	/** 키 세 개가 모두 있을 때만 보낸다. 없으면(로컬·테스트) 보내지 않고 로그만 남긴다 */
	public boolean enabled() {
		return StringUtils.hasText(publicKey) && StringUtils.hasText(privateKey) && StringUtils.hasText(subject);
	}
}
