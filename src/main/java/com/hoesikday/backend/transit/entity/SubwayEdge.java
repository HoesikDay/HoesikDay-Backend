package com.hoesikday.backend.transit.entity;

import static java.util.Objects.requireNonNull;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 구간 (두 지하철역 사이의 이동)
 */
@Getter
@Entity
@Table(
	name = "subway_edges",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_subway_edges_from_to_kind",
		columnNames = {"from_station_id", "to_station_id", "kind"}
	),
	// from_station_id는 위 유니크 인덱스의 선두 컬럼이라 별도 인덱스 불필요
	indexes = @Index(name = "idx_subway_edges_to_station_id", columnList = "to_station_id")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SubwayEdge {

	/** 구간 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 출발역 (FK: from_station_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "from_station_id", nullable = false)
	private SubwayStation fromStation;

	/** 도착역 (FK: to_station_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "to_station_id", nullable = false)
	private SubwayStation toStation;

	/** 구분 */
	@Enumerated(EnumType.STRING)
	@Column(name = "kind", length = 10, nullable = false)
	private EdgeKind kind;

	/** 소요 시간 (분) */
	@Column(name = "minutes", precision = 5, scale = 2, nullable = false)
	private BigDecimal minutes;

	@Builder
	private SubwayEdge(SubwayStation fromStation, SubwayStation toStation, EdgeKind kind, BigDecimal minutes) {
		this.fromStation = requireNonNull(fromStation, "fromStation은 필수입니다.");
		this.toStation = requireNonNull(toStation, "toStation은 필수입니다.");
		this.kind = requireNonNull(kind, "kind는 필수입니다.");
		this.minutes = requireNonNull(minutes, "minutes는 필수입니다.");
	}
}
