package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Route;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 카카오 경로 하나를 구간별로 나눈 것 (분).
 * <p>
 * 카카오 응답에는 출발지 → 첫 역, 마지막 역 → 도착지 걷기 구간이 따로 없고 전체 시간({@code totalTime})에만 들어 있다.
 * 그래서 전체에서 탄 시간·환승 걷기를 뺀 나머지({@code rest})를 "역까지 걷기 + 기다리기"로 본다.
 * 카카오가 대기 시간을 탄 시간에 넣는지 나머지에 넣는지는 응답으로 알 수 없다.
 *
 * @param type         SUBWAY / BUS / BUS_AND_SUBWAY
 * @param ride         지하철·버스를 탄 시간
 * @param transferWalk 환승 때 걷는 시간 (WALKING 구간)
 * @param rest         전체 - 탄 시간 - 환승 걷기
 * @param express      급행·직통 열차를 타는 경로인지
 * @param lines        탄 노선 (확인용, 예: "9호선(급행) > 2호선")
 */
record KakaoBreakdown(String type, double total, double ride, double transferWalk, double rest, int transfers,
	boolean express, String lines) {

	/** 가장 빠른 경로 (카카오가 주는 순서는 시간순이 아니다) */
	static Optional<KakaoBreakdown> fastest(List<Route> routes) {
		return routes.stream()
			.filter(route -> route.properties() != null && route.properties().totalTime() != null)
			.min(Comparator.comparingInt(route -> route.properties().totalTime()))
			.map(KakaoBreakdown::of);
	}

	/** 지하철만 타는 경로 중 가장 빠른 것 (우리 추정과 같은 조건) */
	static Optional<KakaoBreakdown> fastestSubway(List<Route> routes) {
		return fastest(routes.stream()
			.filter(route -> route.properties() != null && "SUBWAY".equals(route.properties().type()))
			.toList());
	}

	static KakaoBreakdown of(Route route) {
		int ride = 0;
		int transferWalk = 0;
		boolean express = false;
		List<String> lines = new ArrayList<>();
		for (Step step : Objects.requireNonNullElse(route.steps(), List.<Step>of())) {
			StepProperties properties = step.properties();
			if (properties == null) {
				continue;
			}
			int time = Objects.requireNonNullElse(properties.time(), 0);
			if ("WALKING".equals(properties.type())) {
				transferWalk += time;
				continue;
			}
			ride += time;
			List<Vehicle> vehicles = Objects.requireNonNullElse(properties.vehicles(), List.of());
			boolean stepExpress = vehicles.stream()
				.map(Vehicle::type)
				.filter(Objects::nonNull)
				.anyMatch(type -> type.contains("급행") || type.contains("직통"));
			express |= stepExpress;
			String name = vehicles.isEmpty() || vehicles.getFirst().name() == null
				? properties.type()
				: vehicles.getFirst().name();
			lines.add(stepExpress ? name + "(급행)" : name);
		}
		int total = route.properties().totalTime();
		return new KakaoBreakdown(route.properties().type(), total / 60.0, ride / 60.0, transferWalk / 60.0,
			(total - ride - transferWalk) / 60.0, Objects.requireNonNullElse(route.properties().transfers(), 0),
			express, String.join(" > ", lines));
	}
}
