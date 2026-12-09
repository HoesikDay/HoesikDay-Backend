package com.hoesikday.backend.push.entity;

import static java.util.Objects.requireNonNull;

import com.hoesikday.backend.global.entity.BaseTimeEntity;
import com.hoesikday.backend.push.client.PushTarget;
import com.hoesikday.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 웹 푸시 구독 (브라우저가 알림을 받는 주소와 암호화 키). 사용자마다 하나다.
 * <p>
 * 지금은 사용자 1명 = 기기 토큰 1개라 사용자마다 저장한다. 같은 사용자가 다시 구독하면 새 값으로 바꾼다.
 * 소셜 로그인으로 한 사용자가 여러 기기를 쓰게 되면 기기 토큰마다로 바꾼다.
 */
@Getter
@Entity
@Table(
	name = "push_subscriptions",
	uniqueConstraints = {
		@UniqueConstraint(name = "uk_push_subscriptions_user_id", columnNames = "user_id"),
		// 같은 브라우저(주소)는 한 사용자에게만 알린다
		@UniqueConstraint(name = "uk_push_subscriptions_endpoint", columnNames = "endpoint")
	}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PushSubscription extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 구독한 사용자 (FK: user_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** 푸시 서버 주소 (브라우저 회사가 정한다. 예: https://fcm.googleapis.com/fcm/send/...) */
	@Column(name = "endpoint", length = 2048, nullable = false)
	private String endpoint;

	/** 브라우저 공개키 (P-256, base64url) */
	@Column(name = "p256dh", length = 100, nullable = false)
	private String p256dh;

	/** 브라우저 auth 비밀 (16바이트, base64url) */
	@Column(name = "auth", length = 50, nullable = false)
	private String auth;

	@Builder
	private PushSubscription(User user, String endpoint, String p256dh, String auth) {
		this.user = requireNonNull(user, "user는 필수입니다.");
		change(endpoint, p256dh, auth);
	}

	/** 같은 사용자가 다시 구독하면(브라우저를 바꾸거나 구독이 갱신되면) 새 값으로 바꾼다 */
	public void change(String endpoint, String p256dh, String auth) {
		this.endpoint = requireNonNull(endpoint, "endpoint는 필수입니다.");
		this.p256dh = requireNonNull(p256dh, "p256dh는 필수입니다.");
		this.auth = requireNonNull(auth, "auth는 필수입니다.");
	}

	public PushTarget target() {
		return new PushTarget(endpoint, p256dh, auth);
	}
}
