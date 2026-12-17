package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.client.KakaoTransitApiResponse;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Fare;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Stop;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.dto.RouteFareResponse;
import com.hoesikday.backend.route.dto.RouteLegKind;
import com.hoesikday.backend.route.dto.RouteLegResponse;
import com.hoesikday.backend.route.dto.RouteResponse;
import com.hoesikday.backend.route.dto.RouteType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 카카오 대중교통 응답을 가는 길 화면의 경로로 바꾼다.
 * <ul>
 *   <li>총 시간이 짧은 순으로 정렬한다 (카카오 순서는 시간순이 아니다: 실제 응답에서 버스 63분 경로가 맨 앞에 왔다).
 *       같으면 환승이 적은 순</li>
 *   <li>출발지 → 첫 정거장, 마지막 정거장 → 도착지 도보 구간을 채운다. 카카오는 이 두 구간을 step으로 주지 않고
 *       {@code totalTime}에만 넣는다 (역 좌표에서 출발하면 totalTime = step 합, 건물 좌표면 그 차이만큼 더 크다).
 *       차이를 두 직선거리의 비율로 나눈다</li>
 *   <li>분은 누적 시간으로 반올림한다: 구간 분을 모두 더하면 경로 분과 같다 (막대 그래프가 총 시간과 맞게)</li>
 *   <li>모르는 경로·구간 종류(카카오가 새 수단을 추가한 경우)가 있는 경로는 뺀다: 화면에 그릴 수 없다</li>
 * </ul>
 */
final class TransitRouteAssembler {

	private static final double SECONDS_PER_MINUTE = 60.0;

	private TransitRouteAssembler() {
	}

	static List<RouteResponse> assemble(List<KakaoTransitApiResponse.Route> routes, LatLng from, LatLng to) {
		List<Draft> drafts = new ArrayList<>();
		for (KakaoTransitApiResponse.Route route : routes) {
			toDraft(route, from, to).ifPresent(drafts::add);
		}
		return drafts.stream()
			.sorted(Comparator.comparingInt(Draft::seconds).thenComparingInt(Draft::transfers))
			.map(Draft::toResponse)
			.toList();
	}

	private static Optional<Draft> toDraft(KakaoTransitApiResponse.Route route, LatLng from, LatLng to) {
		if (route == null || route.properties() == null || route.steps() == null || route.steps().isEmpty()) {
			return Optional.empty();
		}
		Optional<RouteType> type = routeType(route.properties().type());
		if (type.isEmpty()) {
			return Optional.empty();
		}

		List<LegDraft> legs = new ArrayList<>();
		for (Step step : route.steps()) {
			Optional<LegDraft> leg = toLeg(step);
			if (leg.isEmpty()) {
				return Optional.empty();
			}
			legs.add(leg.get());
		}
		addAccessWalks(legs, route.steps(), orZero(route.properties().totalTime()), from, to);

		int seconds = legs.stream().mapToInt(LegDraft::seconds).sum();
		int distance = route.properties().totalDistance() != null
			? route.properties().totalDistance()
			: legs.stream().mapToInt(LegDraft::distanceMeters).sum();
		return Optional.of(new Draft(type.get(), seconds, distance, orZero(route.properties().transfers()),
			fare(route.properties().fare()), legs));
	}

	/**
	 * totalTime − step 합 = 출발지·도착지까지 걷는 시간. 첫 step 경로의 시작점까지, 마지막 step 경로의 끝점부터의 직선거리 비율로 나눈다.
	 * 앞뒤 구간이 이미 걷기면 그 구간에 더한다.
	 */
	private static void addAccessWalks(List<LegDraft> legs, List<Step> steps, int totalSeconds, LatLng from,
		LatLng to) {
		int stepSeconds = legs.stream().mapToInt(LegDraft::seconds).sum();
		int gap = totalSeconds - stepSeconds;
		if (gap <= 0) {
			return;
		}
		double startMeters = firstPoint(steps.getFirst())
			.map(point -> from.distanceMetersTo(point.latitude(), point.longitude()))
			.orElse(0.0);
		double endMeters = lastPoint(steps.getLast())
			.map(point -> to.distanceMetersTo(point.latitude(), point.longitude()))
			.orElse(0.0);
		double share = startMeters + endMeters > 0 ? startMeters / (startMeters + endMeters) : 0.5;
		int startSeconds = (int) Math.round(gap * share);
		int endSeconds = gap - startSeconds;

		if (startSeconds > 0) {
			LegDraft walk = LegDraft.walk(startSeconds, (int) Math.round(startMeters));
			if (legs.getFirst().kind() == RouteLegKind.WALK) {
				legs.set(0, legs.getFirst().plus(walk));
			} else {
				legs.addFirst(walk);
			}
		}
		if (endSeconds > 0) {
			LegDraft walk = LegDraft.walk(endSeconds, (int) Math.round(endMeters));
			if (legs.getLast().kind() == RouteLegKind.WALK) {
				legs.set(legs.size() - 1, legs.getLast().plus(walk));
			} else {
				legs.addLast(walk);
			}
		}
	}

	private static Optional<LegDraft> toLeg(Step step) {
		if (step == null || step.properties() == null) {
			return Optional.empty();
		}
		StepProperties properties = step.properties();
		Optional<RouteLegKind> kind = legKind(properties.type());
		if (kind.isEmpty()) {
			return Optional.empty();
		}
		int seconds = orZero(properties.time());
		int distance = orZero(properties.distance());
		if (kind.get() == RouteLegKind.WALK) {
			return Optional.of(LegDraft.walk(seconds, distance));
		}

		List<Vehicle> vehicles = properties.vehicles() == null ? List.of() : properties.vehicles();
		Vehicle vehicle = vehicles.isEmpty() ? null : vehicles.getFirst();
		List<Stop> stops = properties.stops() == null ? List.of() : properties.stops();
		return Optional.of(new LegDraft(kind.get(), seconds, distance,
			vehicle == null ? null : vehicle.name(),
			vehicle == null ? null : vehicle.type(),
			Math.max(0, vehicles.size() - 1),
			stops.isEmpty() ? null : stops.getFirst().name(),
			stops.isEmpty() ? null : stops.getLast().name(),
			stops.isEmpty() ? null : stops.size() - 1));
	}

	private static Optional<RouteType> routeType(String type) {
		if (type == null) {
			return Optional.empty();
		}
		return switch (type) {
			case "SUBWAY" -> Optional.of(RouteType.SUBWAY);
			case "BUS" -> Optional.of(RouteType.BUS);
			case "BUS_AND_SUBWAY" -> Optional.of(RouteType.BUS_AND_SUBWAY);
			default -> Optional.empty();
		};
	}

	private static Optional<RouteLegKind> legKind(String type) {
		if (type == null) {
			return Optional.empty();
		}
		return switch (type) {
			case "WALKING" -> Optional.of(RouteLegKind.WALK);
			case "SUBWAY" -> Optional.of(RouteLegKind.SUBWAY);
			case "BUS" -> Optional.of(RouteLegKind.BUS);
			default -> Optional.empty();
		};
	}

	private static RouteFareResponse fare(Fare fare) {
		if (fare == null) {
			return null;
		}
		if (fare.value() != null) {
			return new RouteFareResponse(fare.value(), fare.value());
		}
		if (fare.min() != null && fare.max() != null) {
			return new RouteFareResponse(fare.min(), fare.max());
		}
		return null;
	}

	/** step 경로의 시작점 ([경도, 위도]) */
	private static Optional<LatLng> firstPoint(Step step) {
		if (step.path() == null || step.path().points() == null || step.path().points().isEmpty()) {
			return Optional.empty();
		}
		return toLatLng(step.path().points().getFirst());
	}

	private static Optional<LatLng> lastPoint(Step step) {
		if (step.path() == null || step.path().points() == null || step.path().points().isEmpty()) {
			return Optional.empty();
		}
		return toLatLng(step.path().points().getLast());
	}

	private static Optional<LatLng> toLatLng(List<Double> point) {
		if (point == null || point.size() < 2 || point.get(0) == null || point.get(1) == null) {
			return Optional.empty();
		}
		return Optional.of(new LatLng(point.get(1), point.get(0)));
	}

	private static int orZero(Integer value) {
		return value == null ? 0 : value;
	}

	/** 초 단위 경로. 분으로 바꾸는 건 마지막에 한 번만 한다 */
	private record Draft(RouteType type, int seconds, int distanceMeters, int transfers, RouteFareResponse fare,
		List<LegDraft> legs) {

		RouteResponse toResponse() {
			List<RouteLegResponse> legResponses = new ArrayList<>();
			int elapsed = 0;
			for (LegDraft leg : legs) {
				int before = minutes(elapsed);
				elapsed += leg.seconds();
				legResponses.add(leg.toResponse(minutes(elapsed) - before));
			}
			return new RouteResponse(type, minutes(seconds), distanceMeters, transfers, fare, legResponses);
		}

		private static int minutes(int seconds) {
			return (int) Math.round(seconds / SECONDS_PER_MINUTE);
		}
	}

	private record LegDraft(RouteLegKind kind, int seconds, int distanceMeters, String lineName, String lineType,
		int otherLineCount, String boardStop, String alightStop, Integer stopCount) {

		static LegDraft walk(int seconds, int distanceMeters) {
			return new LegDraft(RouteLegKind.WALK, seconds, distanceMeters, null, null, 0, null, null, null);
		}

		/** 걷기 둘을 하나로 합친다 */
		LegDraft plus(LegDraft walk) {
			return walk(seconds + walk.seconds(), distanceMeters + walk.distanceMeters());
		}

		RouteLegResponse toResponse(int minutes) {
			return new RouteLegResponse(kind, minutes, distanceMeters, lineName, lineType, otherLineCount, boardStop,
				alightStop, stopCount);
		}
	}
}
