package com.hoesikday.backend.transit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 열차가 한 역을 떠나 다음 정차역에 도착하는 연결, 막차 계산용.
 * 적재(load-subway-edges)만 쓰고 서버는 시작할 때 메모리에 올려 읽기만 하므로, 엔티티는 테이블 정의용
 */
@Getter
@Entity
@Table(name = "train_connections")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TrainConnection {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "day_type", length = 10, nullable = false)
	private DayType dayType;

	/**
	 * 한 번의 운행을 구분하는 번호, 적재할 때 부여.
	 * KRIC 열차 번호는 노선마다 따로이고 하루에 재사용되기도 해 미사용
	 */
	@Column(name = "trip", nullable = false)
	private int trip;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "from_station_id", nullable = false)
	private SubwayStation fromStation;

	/** 운행일 0시부터의 초. 03시 전은 다음 날로 보고 24시간 추가 (00:10 → 87000) */
	@Column(name = "departure_seconds", nullable = false)
	private int departureSeconds;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "to_station_id", nullable = false)
	private SubwayStation toStation;

	/** 출발 시각과 같은 기준 */
	@Column(name = "arrival_seconds", nullable = false)
	private int arrivalSeconds;
}
