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
 * 열차 연결 (한 열차가 한 역을 떠나 바로 다음 정차역에 닿는 것). 막차 계산에 쓴다.
 * <p>
 * KRIC 시각표의 "열차가 역에 서는 시각"을 열차 순서로 이어 두 정차를 한 줄로 저장한다. 막차 계산(Connection Scan)은
 * 정차가 아니라 이 연결을 출발 시각 순서로 훑기 때문이다. 적재(load-subway-edges)만 쓰고 지우며, 서버는 시작할 때
 * 메모리에 올려 읽기만 한다. 그래서 JPA로 저장하지 않고 테이블 정의용으로만 둔다.
 */
@Getter
@Entity
@Table(name = "train_connections")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TrainConnection {

	/** 연결 ID */
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 요일 구분 (평일·휴일 시각표) */
	@Enumerated(EnumType.STRING)
	@Column(name = "day_type", length = 10, nullable = false)
	private DayType dayType;

	/**
	 * 운행 번호. 같은 열차의 한 번 운행이 같은 번호다 (적재할 때 매긴다).
	 * KRIC 열차 번호는 노선마다 따로이고 하루에 다시 쓰이기도 해 그대로 쓰지 않는다
	 */
	@Column(name = "trip", nullable = false)
	private int trip;

	/** 출발역 (FK: from_station_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "from_station_id", nullable = false)
	private SubwayStation fromStation;

	/** 출발 시각: 운행일 0시부터 초. 03시 전은 다음 날로 보고 24시간을 더한다 (00:10 → 87000) */
	@Column(name = "departure_seconds", nullable = false)
	private int departureSeconds;

	/** 도착역 (FK: to_station_id) */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "to_station_id", nullable = false)
	private SubwayStation toStation;

	/** 도착 시각: 출발 시각과 같은 기준 */
	@Column(name = "arrival_seconds", nullable = false)
	private int arrivalSeconds;
}
