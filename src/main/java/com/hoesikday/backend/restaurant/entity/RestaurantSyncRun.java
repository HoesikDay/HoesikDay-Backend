package com.hoesikday.backend.restaurant.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 음식점 데이터 동기화 실행 이력
 * <p>
 * 동기화 1회 = 1행. {@link #start}로 시작해 {@link #succeed} 또는 {@link #fail}로 끝난다.
 */
@Getter
@Entity
@Table(name = "restaurant_sync_runs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RestaurantSyncRun {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 시작 일시 */
	@Column(name = "started_at", nullable = false, updatable = false)
	private LocalDateTime startedAt;

	/** 종료 일시 (실행 중이면 null) */
	@Column(name = "finished_at")
	private LocalDateTime finishedAt;

	/** 데이터 출처 */
	@Column(name = "source", length = 10, nullable = false)
	private String source;

	/** 새로 추가된 음식점 수 */
	@ColumnDefault("0")
	@Column(name = "inserted", nullable = false)
	private int inserted;

	/** 갱신된 음식점 수 */
	@ColumnDefault("0")
	@Column(name = "updated", nullable = false)
	private int updated;

	/** 폐업 처리된 음식점 수 */
	@ColumnDefault("0")
	@Column(name = "closed", nullable = false)
	private int closed;

	/** 실행 상태 */
	@Enumerated(EnumType.STRING)
	@Column(name = "status", length = 10, nullable = false)
	private SyncStatus status;

	/** 실패 시 오류 내용 */
	@JdbcTypeCode(SqlTypes.LONG32VARCHAR)
	@Column(name = "error")
	private String error;

	private RestaurantSyncRun(String source) {
		this.source = requireNonNull(source, "source는 필수입니다.");
		this.startedAt = LocalDateTime.now();
		this.status = SyncStatus.RUNNING;
	}

	public static RestaurantSyncRun start(String source) {
		return new RestaurantSyncRun(source);
	}

	public void succeed(int inserted, int updated, int closed) {
		this.inserted = inserted;
		this.updated = updated;
		this.closed = closed;
		this.status = SyncStatus.SUCCESS;
		this.finishedAt = LocalDateTime.now();
	}

	public void fail(String error) {
		this.error = error;
		this.status = SyncStatus.FAILED;
		this.finishedAt = LocalDateTime.now();
	}
}
