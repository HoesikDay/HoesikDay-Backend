package com.hoesikday.backend.transit.kric;

/**
 * 한 열차가 한 역에 서는 시각 (HHMMSS). 출발역의 도착 시각, 종착역의 출발 시각은 null 가능.
 * 방향·행선지가 없어, 같은 열차 번호의 정차를 시각순으로 이어야 역 순서 확인 가능
 */
public record KricStop(
	String trainNo,
	String arrival,
	String departure
) {
}
