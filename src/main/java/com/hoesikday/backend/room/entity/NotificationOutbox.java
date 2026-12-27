package com.hoesikday.backend.room.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 보낼 알림 (아웃박스). 확정과 같은 트랜잭션에 저장해, 확정은 됐는데 알림만 사라지는 경우를 방지.
 * 저장된 알림은 NotificationPublisher가 Kafka로 발행
 */
@Getter
@Entity
@Table(name = "notification_outbox")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationOutbox extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 회식이 삭제돼도 남는 기록이라 연관관계 대신 ID만 저장 */
	@Column(name = "room_id", nullable = false)
	private Long roomId;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", length = 20, nullable = false)
	private NotificationType type;

	/** 받는 사람 */
	@Column(name = "user_ids", nullable = false)
	private List<Long> userIds;

	@Column(name = "title", length = 300, nullable = false)
	private String title;

	@Column(name = "body", length = 500, nullable = false)
	private String body;

	/** 이 시각까지는 한 서버가 발행을 맡아 다른 서버는 제외. 발행 중에 서버가 꺼지면 이 시각 뒤에 다시 발행 */
	@Column(name = "claimed_until")
	private LocalDateTime claimedUntil;

	/** Kafka에 넣은 일시, null이면 발행 대기 */
	@Column(name = "published_at")
	private LocalDateTime publishedAt;

	@Builder
	private NotificationOutbox(Long roomId, NotificationType type, List<Long> userIds, String title, String body) {
		this.roomId = requireNonNull(roomId, "roomId는 필수입니다.");
		this.type = requireNonNull(type, "type은 필수입니다.");
		this.userIds = List.copyOf(userIds);
		this.title = requireNonNull(title, "title은 필수입니다.");
		this.body = requireNonNull(body, "body는 필수입니다.");
	}

	public void claim(LocalDateTime until) {
		this.claimedUntil = until;
	}
}
