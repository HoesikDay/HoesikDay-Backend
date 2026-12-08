package com.hoesikday.backend.transit.kric;

/**
 * 도시철도 전체노선정보의 역 한 줄 (노선 안의 역).
 *
 * @param operatorCode 운영기관 코드 (railOprIsttCd, 예: S1 서울교통공사, KR 코레일). 한 노선을 여러 기관이 나눠 운영한다
 * @param lineCode     노선 코드 (lnCd, 예: 2, K1)
 * @param stationCode  역 코드 (stinCd). 운영기관·노선 안에서만 유일하다
 * @param stationName  역 이름 (괄호 부제가 붙어 있을 수 있다, 예: 충정로(경기대입구))
 * @param order        노선 안의 순서 (stinConsOrdr). 지선이 섞여 있어 이 순서로 이웃 역을 정할 수는 없다
 */
public record KricRouteStation(
	String operatorCode,
	String lineCode,
	String stationCode,
	String stationName,
	int order
) {
}
