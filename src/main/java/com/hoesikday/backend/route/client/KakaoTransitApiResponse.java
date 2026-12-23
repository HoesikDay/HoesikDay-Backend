package com.hoesikday.backend.route.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * 카카오맵 대중교통 경로 조회 응답에서 쓰는 부분 (실제 응답 기준). 시간은 초, 거리는 m.
 * 노선 색, 종착역 방향, 대기 시간은 응답에 없고, 출발·도착 도보 시간은 totalTime에만 포함
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KakaoTransitApiResponse(String status, List<Route> routes) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Route(RouteProperties properties, List<Step> steps) {
	}

	/** type: SUBWAY / BUS / BUS_AND_SUBWAY */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record RouteProperties(String type, Integer totalDistance, Integer totalTime, Integer transfers,
		Fare fare) {
	}

	/** 요금이 하나면 value, 탈 수 있는 버스가 여러 대라 요금이 다르면 min·max만 존재 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Fare(Integer value, Integer min, Integer max) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Step(StepProperties properties, Path path) {
	}

	/**
	 * type: SUBWAY / BUS / WALKING(환승 도보), stops: 첫 번째가 탄 곳, 마지막이 내린 곳.
	 * vehicles: 이 구간에 탈 수 있는 노선, 버스는 여러 대 가능 (예: 147, 360, 420)
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record StepProperties(String type, Integer distance, Integer time, String guidance, List<Stop> stops,
		List<Vehicle> vehicles) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Stop(String name) {
	}

	/** type: 지하철은 일반·급행, 버스는 간선·지선·마을·광역·직행 등 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Vehicle(String name, String type) {
	}

	/** points: [경도, 위도] 목록 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Path(List<List<Double>> points) {
	}
}
