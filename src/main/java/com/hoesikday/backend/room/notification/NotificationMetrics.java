package com.hoesikday.backend.room.notification;

import com.hoesikday.backend.room.repository.NotificationOutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Kafka 발행을 기다리는 알림 수를 지표로 공개. 모든 서버가 같은 DB를 세므로 합치지 말고 max로 조회 */
@Component
@RequiredArgsConstructor
public class NotificationMetrics implements MeterBinder {

	private final NotificationOutboxRepository outboxRepository;

	@Override
	public void bindTo(MeterRegistry registry) {
		Gauge.builder("hoesikday.notification.pending", outboxRepository,
				NotificationOutboxRepository::countByPublishedAtIsNull)
			.description("Kafka 발행을 기다리는 알림 수")
			.register(registry);
	}
}
