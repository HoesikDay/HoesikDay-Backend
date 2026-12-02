package com.hoesikday.backend.transit.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 막차
 */
@Getter
@Entity
@Table(
	name = "last_trains",
	indexes = @Index(name = "idx_last_trains_station_id", columnList = "station_id")
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LastTrain {

	/** 막차 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 역 (FK: station_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "station_id", nullable = false)
	private SubwayStation station;

	/** 방향 */
	@Enumerated(EnumType.STRING)
	@Column(name = "direction", length = 10, nullable = false)
	private Direction direction;

	/** 요일 구분 */
	@Enumerated(EnumType.STRING)
	@Column(name = "day_type", length = 10, nullable = false)
	private DayType dayType;

	/** 행선지 */
	@Column(name = "destination", length = 50, nullable = false)
	private String destination;

	/** 출발 시간 */
	@Column(name = "depart_time", nullable = false)
	private LocalTime departTime;

	/** 출처 */
	@Column(name = "source", length = 30, nullable = false)
	private String source;

	/** 갱신 날짜 (DB에 마지막으로 넣거나 갱신한 시점, 자동 기록) */
	@LastModifiedDate
	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@Builder
	private LastTrain(SubwayStation station, Direction direction, DayType dayType, String destination,
		LocalTime departTime, String source) {
		this.station = requireNonNull(station, "station은 필수입니다.");
		this.direction = requireNonNull(direction, "direction은 필수입니다.");
		this.dayType = requireNonNull(dayType, "dayType은 필수입니다.");
		this.destination = requireNonNull(destination, "destination은 필수입니다.");
		this.departTime = requireNonNull(departTime, "departTime은 필수입니다.");
		this.source = requireNonNull(source, "source는 필수입니다.");
	}
}
