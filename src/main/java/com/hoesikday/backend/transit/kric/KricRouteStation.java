package com.hoesikday.backend.transit.kric;

/**
 * 도시철도 전체노선정보의 역 한 줄. 역 코드는 운영기관·노선 안에서만 유일.
 * order는 지선이 섞여 있어 이웃 역 판단에 사용 불가
 */
public record KricRouteStation(
	String operatorCode,
	String lineCode,
	String stationCode,
	String stationName,
	int order
) {
}
