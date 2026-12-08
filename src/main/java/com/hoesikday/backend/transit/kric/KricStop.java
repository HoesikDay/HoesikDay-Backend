package com.hoesikday.backend.transit.kric;

/**
 * 열차별 운행시각표의 한 줄 (한 열차가 한 역에 서는 시각).
 * 방향·행선지는 오지 않는다. 같은 열차 번호의 정차를 시각순으로 이어야 열차가 지나는 역 순서를 알 수 있다.
 *
 * @param trainNo   열차 번호 (trnNo). 9호선은 급행이 E, 일반이 C로 시작한다
 * @param arrival   도착 시각 (arvTm, HHMMSS). 출발역이면 비어 있을 수 있다
 * @param departure 출발 시각 (dptTm, HHMMSS). 종착역이면 비어 있을 수 있다
 */
public record KricStop(
	String trainNo,
	String arrival,
	String departure
) {
}
