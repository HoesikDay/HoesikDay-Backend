package com.hoesikday.backend.push.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * publicKey, privateKey, subject는 .env의 VAPID 키와 연락처(예: mailto:team@example.com).
 * publicKey는 프론트가 브라우저 구독을 만들 때도 사용, ttl은 브라우저가 꺼져 있을 때 푸시 서버의 알림 보관 시간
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

	/** 세 값이 모두 있을 때만 전송, 없으면(로컬·테스트) 로그만 기록 */
	public boolean enabled() {
		return StringUtils.hasText(publicKey) && StringUtils.hasText(privateKey) && StringUtils.hasText(subject);
	}
}
