package com.hoesikday.backend.room.notification;

import com.hoesikday.backend.push.service.PushSender;
import com.hoesikday.backend.room.entity.NotificationDelivery;
import com.hoesikday.backend.room.entity.NotificationType;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.repository.NotificationDeliveryRepository;
import com.hoesikday.backend.room.repository.RoomRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kafka의 알림을 한 사람씩 웹 푸시로 전송. 실패하면 예외를 던져 NotificationConsumerConfig의 재시도로 처리.
 * 전송한 뒤 기록하기 전에 서버가 꺼지면 그 한 건은 다시 전송 (푸시 서버와 DB를 한 트랜잭션으로 묶을 수 없음)
 */
@Component
public class NotificationConsumer {

	private final NotificationDeliveryRepository deliveryRepository;
	private final RoomRepository roomRepository;
	private final PushSender pushSender;
	private final JsonMapper jsonMapper;
	private final Clock clock;
	private final TransactionTemplate readOnly;

	public NotificationConsumer(NotificationDeliveryRepository deliveryRepository, RoomRepository roomRepository,
		PushSender pushSender, JsonMapper jsonMapper, Clock clock, PlatformTransactionManager transactionManager) {
		this.deliveryRepository = deliveryRepository;
		this.roomRepository = roomRepository;
		this.pushSender = pushSender;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.readOnly = new TransactionTemplate(transactionManager);
		this.readOnly.setReadOnly(true);
	}

	@KafkaListener(topics = NotificationTopicConfig.TOPIC)
	public void consume(String value) {
		NotificationMessage message = jsonMapper.readValue(value, NotificationMessage.class);
		// 푸시 서버를 기다리는 동안 DB 트랜잭션을 잡지 않도록 확인을 먼저 끝냄
		boolean needed = Boolean.TRUE.equals(readOnly.execute(status -> isNeeded(message)));
		if (!needed) {
			return;
		}
		pushSender.send(message.userId(),
			RoomPushNotifier.message(message.roomId(), message.title(), message.body()));
		deliveryRepository.save(NotificationDelivery.builder()
			.notificationId(message.notificationId())
			.userId(message.userId())
			.build());
	}

	/** 이미 보냈거나, 늦게 처리하는 사이 의미가 없어진 알림은 제외 */
	private boolean isNeeded(NotificationMessage message) {
		if (deliveryRepository.existsByNotificationIdAndUserId(message.notificationId(), message.userId())) {
			return false;
		}
		Room room = roomRepository.findById(message.roomId()).orElse(null);
		// 삭제된 회식
		if (room == null) {
			return false;
		}
		// 취소한 뒤 다시 확정했으면 새 확정 알림만 전송
		if (message.type() == NotificationType.CANCELED) {
			return !room.isConfirmed();
		}
		// 확정이 바뀌면 리마인드 기록이 지워지므로, 기록이 없으면 이전 일정의 리마인드
		if (message.type() == NotificationType.REMIND && room.getRemindedAt() == null) {
			return false;
		}
		// 확정이 취소됐거나 이미 시작한 회식
		LocalDateTime startAt = room.confirmedStartAt();
		return room.isConfirmed() && (startAt == null || LocalDateTime.now(clock).isBefore(startAt));
	}
}
