package com.hoesikday.backend.room.notification;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 푸시 서버의 일시적인 실패를 다시 시도하는 간격(두 배씩 증가)과 횟수 */
@ConfigurationProperties(prefix = "notification.retry")
public record NotificationRetryProperties(Duration initialInterval, int maxRetries) {
}
