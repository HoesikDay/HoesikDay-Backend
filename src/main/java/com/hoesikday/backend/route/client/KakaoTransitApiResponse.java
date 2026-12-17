package com.hoesikday.backend.route.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * 카카오맵 대중교통 경로 조회({@code GET /v2/routing/publictraffic}) 응답에서 쓰는 부분.
 * 필드는 실제 응답(2026-12-17, 강남역 → 여의도역 등)을 보고 정했다. 시간은 초, 거리는 m다.
 * <p>
 * 실제 응답에 없는 것: 노선 색, 종착역 방향, 대기 시간, 출발지 → 첫 정거장·마지막 정거장 → 도착지 도보 구간
 * (도보 시간은 {@code totalTime}에만 들어 있다).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KakaoTransitApiResponse(String status, List<Route> routes) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Route(RouteProperties properties, List<Step> steps) {
	}

	/** @param type SUBWAY / BUS / BUS_AND_SUBWAY */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record RouteProperties(String type, Integer totalDistance, Integer totalTime, Integer transfers,
		Fare fare) {
	}

	/** 요금이 하나면 value, 같은 구간에 탈 수 있는 버스가 여러 대라 요금이 갈리면 min·max만 온다 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Fare(Integer value, Integer min, Integer max) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Step(StepProperties properties, Path path) {
	}

	/**
	 * @param type     SUBWAY / BUS / WALKING (WALKING은 환승 때 걷는 구간)
	 * @param stops    지나는 정거장 (첫 번째가 탄 곳, 마지막이 내린 곳)
	 * @param vehicles 이 구간에 탈 수 있는 노선. 버스는 여러 대일 수 있다 (예: 147, 360, 420)
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record StepProperties(String type, Integer distance, Integer time, String guidance, List<Stop> stops,
		List<Vehicle> vehicles) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Stop(String name) {
	}

	/** @param type 지하철은 일반·급행, 버스는 간선·지선·마을·광역·직행 등 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Vehicle(String name, String type) {
	}

	/** @param points [경도, 위도] 목록 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Path(List<List<Double>> points) {
	}
}
