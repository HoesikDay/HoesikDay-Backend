package com.hoesikday.backend.user.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 기기 토큰. 원문 없이 SHA-256 해시만 저장 */
@Getter
@Entity
@Table(
	name = "device_tokens",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_device_tokens_token_hash",
		columnNames = "token_hash"
	),
	indexes = @Index(name = "idx_device_tokens_user_id", columnList = "user_id")
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeviceToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** SHA-256 hex 64자 */
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "token_hash", length = 64, nullable = false)
	private String tokenHash;

	@Column(name = "user_agent", length = 300)
	private String userAgent;

	@Column(name = "last_seen_at")
	private LocalDateTime lastSeenAt;

	/** null이면 유효한 토큰 */
	@Column(name = "revoked_at")
	private LocalDateTime revokedAt;

	@CreatedDate
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Builder
	private DeviceToken(User user, String tokenHash, String userAgent) {
		this.user = requireNonNull(user, "user는 필수입니다.");
		this.tokenHash = requireNonNull(tokenHash, "tokenHash는 필수입니다.");
		this.userAgent = userAgent;
	}

	/** 요청마다 UPDATE하지 않도록 interval이 지났을 때만 갱신, 갱신했으면 true */
	public boolean markUsed(LocalDateTime now, Duration interval) {
		if (lastSeenAt != null && lastSeenAt.plus(interval).isAfter(now)) {
			return false;
		}
		this.lastSeenAt = now;
		return true;
	}

	/** 이미 무효화된 토큰은 처음 무효화한 시각 유지 */
	public void revoke() {
		if (this.revokedAt == null) {
			this.revokedAt = LocalDateTime.now();
		}
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}
}
