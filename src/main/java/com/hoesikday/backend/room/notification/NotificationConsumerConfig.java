package com.hoesikday.backend.room.notification;

import com.hoesikday.backend.push.service.PushDeliveryException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

@Slf4j
@Configuration
@EnableConfigurationProperties(NotificationRetryProperties.class)
public class NotificationConsumerConfig {

	private static final BackOff NO_RETRY = new FixedBackOff(0, 0);

	/**
	 * 실패한 알림을 제자리에서 다시 시도하고, 끝까지 실패하면 DLT에 보관한 뒤 다음 알림으로 진행.
	 * 같은 회식의 알림 순서를 지키기 위해 같은 파티션의 뒤 알림은 재시도가 끝날 때까지 대기
	 */
	@Bean
	public DefaultErrorHandler notificationErrorHandler(KafkaOperations<?, ?> kafkaOperations,
		NotificationRetryProperties retry, MeterRegistry meterRegistry) {
		ExponentialBackOff backOff = new ExponentialBackOff(retry.initialInterval().toMillis(), 2);
		backOff.setMaxAttempts(retry.maxRetries());
		DefaultErrorHandler errorHandler =
			new DefaultErrorHandler(new DeadLetterPublishingRecoverer(kafkaOperations), backOff);
		// 읽을 수 없는 메시지는 다시 시도해도 실패
		errorHandler.addNotRetryableExceptions(JacksonException.class);
		errorHandler.setBackOffFunction((record, exception) ->
			exception instanceof PushDeliveryException e && !e.isRetryable() ? NO_RETRY : null);
		// 한 번도 없었어도 0으로 보이도록 미리 등록
		Counter deadLetters = Counter.builder("hoesikday.notification.dead.letters")
			.description("끝까지 보내지 못해 DLT에 보관한 알림 수")
			.register(meterRegistry);
		errorHandler.setRetryListeners(new RetryListener() {

			@Override
			public void failedDelivery(ConsumerRecord<?, ?> record, Exception exception, int attempt) {
				// 시도할 때마다의 결과는 PushSender의 지표로 확인
			}

			@Override
			public void recovered(ConsumerRecord<?, ?> record, Exception exception) {
				deadLetters.increment();
				log.warn("알림을 끝까지 보내지 못해 DLT에 보관합니다 (파티션 {}, 오프셋 {}): {}", record.partition(),
					record.offset(), exception.getMessage());
			}
		});
		return errorHandler;
	}
}
