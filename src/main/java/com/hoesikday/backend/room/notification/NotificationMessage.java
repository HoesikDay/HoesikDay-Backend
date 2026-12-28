package com.hoesikday.backend.room.notification;

import com.hoesikday.backend.room.entity.NotificationOutbox;
import com.hoesikday.backend.room.entity.NotificationType;
import java.util.List;

/**
 * Kafka로 보내는 알림 한 건. 한 명의 실패가 다른 사람에게 영향을 주지 않도록 받는 사람마다 하나.
 * 서버가 발행 도중 꺼지면 같은 알림이 다시 올 수 있으며 notificationId와 userId로 구분.
 * 푸시 구독 주소와 키는 넣지 않고 전송할 때 DB에서 조회
 */
public record NotificationMessage(Long notificationId, Long roomId, NotificationType type, Long userId, String title,
	String body) {

	static List<NotificationMessage> of(NotificationOutbox outbox) {
		return outbox.getUserIds().stream()
			.map(userId -> new NotificationMessage(outbox.getId(), outbox.getRoomId(), outbox.getType(), userId,
				outbox.getTitle(), outbox.getBody()))
			.toList();
	}
}
