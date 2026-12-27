package com.hoesikday.backend.room.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 처리가 끝난 알림. Kafka가 같은 메시지를 다시 전달해도 두 번 보내지 않기 위한 기록 */
@Getter
@Entity
@Table(
	name = "notification_deliveries",
	uniqueConstraints = @UniqueConstraint(name = "uk_notification_deliveries_notification_id_user_id",
		columnNames = {"notification_id", "user_id"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationDelivery extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** NotificationOutbox의 ID */
	@Column(name = "notification_id", nullable = false)
	private Long notificationId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Builder
	private NotificationDelivery(Long notificationId, Long userId) {
		this.notificationId = requireNonNull(notificationId, "notificationId는 필수입니다.");
		this.userId = requireNonNull(userId, "userId는 필수입니다.");
	}
}
