package com.hoesikday.backend.room.notification;

import com.hoesikday.backend.room.entity.NotificationOutbox;
import com.hoesikday.backend.room.repository.NotificationDeliveryRepository;
import com.hoesikday.backend.room.repository.NotificationOutboxRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 아웃박스에 저장된 알림을 Kafka로 발행.
 * Kafka를 기다리는 동안 DB 트랜잭션을 잡지 않도록 고르기 → 발행 → 완료 표시로 분리.
 * 발행한 뒤 완료 표시 전에 서버가 꺼지면 같은 알림을 다시 발행 (유실 대신 중복 허용)
 */
@Slf4j
@Component
public class NotificationPublisher {

	static final int BATCH_SIZE = 10;
	/** 한 묶음이 가장 오래 걸리는 시간(delivery.timeout 5초 × 10건)보다 길게 설정 */
	static final Duration CLAIM = Duration.ofMinutes(1);
	/** 발행이 끝난 알림과 처리 기록의 보관 기간 */
	static final Duration RETENTION = Duration.ofDays(7);

	private final NotificationOutboxRepository outboxRepository;
	private final NotificationDeliveryRepository deliveryRepository;
	private final KafkaTemplate<String, String> kafkaTemplate;
	private final KafkaAdmin kafkaAdmin;
	private final JsonMapper jsonMapper;
	private final Clock clock;
	private final TransactionTemplate transaction;

	private volatile boolean topicReady;
	/** Kafka가 꺼져 있는 동안 1초마다 같은 로그를 남기지 않기 위한 표시 */
	private volatile boolean failing;

	public NotificationPublisher(NotificationOutboxRepository outboxRepository,
		NotificationDeliveryRepository deliveryRepository, KafkaTemplate<String, String> kafkaTemplate, KafkaAdmin kafkaAdmin,
		JsonMapper jsonMapper, Clock clock, PlatformTransactionManager transactionManager) {
		this.outboxRepository = outboxRepository;
		this.deliveryRepository = deliveryRepository;
		this.kafkaTemplate = kafkaTemplate;
		this.kafkaAdmin = kafkaAdmin;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/** 밀린 알림이 없어질 때까지 발행, 실패하면 멈추고 다음 실행에서 이어서 발행 */
	@Scheduled(fixedDelay = 1_000, initialDelay = 1_000)
	public void publishPending() {
		while (publishBatch() == BATCH_SIZE) {
			// 한 묶음을 모두 발행했으면 남은 알림이 더 있을 수 있음
		}
	}

	@Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
	public void deleteOld() {
		LocalDateTime before = LocalDateTime.now(clock).minus(RETENTION);
		int published = outboxRepository.deletePublishedBefore(before);
		int delivered = deliveryRepository.deleteCreatedBefore(before);
		log.info("오래된 알림 {}건과 처리 기록 {}건을 정리했습니다.", published, delivered);
	}

	/** 발행한 알림 수 */
	private int publishBatch() {
		List<NotificationOutbox> batch = transaction.execute(status -> claim());
		if (batch.isEmpty()) {
			return 0;
		}
		List<Long> published = new ArrayList<>();
		try {
			prepareTopic();
			for (NotificationOutbox outbox : batch) {
				publish(outbox);
				published.add(outbox.getId());
			}
			if (failing) {
				log.info("Kafka 알림 발행이 복구됐습니다.");
				failing = false;
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (ExecutionException | RuntimeException e) {
			topicReady = false;
			if (!failing) {
				log.warn("알림을 Kafka에 발행하지 못해 복구될 때까지 다시 시도합니다.", e);
				failing = true;
			}
		} finally {
			finish(batch, published);
		}
		return published.size();
	}

	private List<NotificationOutbox> claim() {
		if (!outboxRepository.tryLockForClaim()) {
			return List.of();
		}
		LocalDateTime now = LocalDateTime.now(clock);
		List<NotificationOutbox> batch = outboxRepository.findPublishable(now, Limit.of(BATCH_SIZE));
		batch.forEach(outbox -> outbox.claim(now.plus(CLAIM)));
		return batch;
	}

	/** 서버를 켤 때 Kafka가 꺼져 있었어도 나중에 토픽을 만들 수 있도록 발행 직전에 확인 */
	private void prepareTopic() {
		if (!topicReady && !kafkaAdmin.initialize()) {
			throw new IllegalStateException("Kafka 토픽을 준비하지 못했습니다.");
		}
		topicReady = true;
	}

	/** 같은 회식의 알림이 순서대로 처리되도록 회식 ID를 키로 사용, 다음 알림은 저장을 확인한 뒤 발행 */
	private void publish(NotificationOutbox outbox) throws ExecutionException, InterruptedException {
		String key = String.valueOf(outbox.getRoomId());
		CompletableFuture<?>[] sends = NotificationMessage.of(outbox).stream()
			.map(message -> kafkaTemplate.send(NotificationTopicConfig.TOPIC, key, jsonMapper.writeValueAsString(message)))
			.toArray(CompletableFuture[]::new);
		CompletableFuture.allOf(sends).get();
	}

	private void finish(List<NotificationOutbox> batch, List<Long> published) {
		if (!published.isEmpty()) {
			outboxRepository.markPublished(published, LocalDateTime.now(clock));
		}
		if (published.size() < batch.size()) {
			outboxRepository.release(batch.stream().map(NotificationOutbox::getId).toList());
		}
	}
}
