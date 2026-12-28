package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.transit.loader.RideEdgeBuilder.RideEdge;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * KRIC 시각표가 없는 2호선 지선(성수~신설동, 신도림~까치산)의 구간 추정.
 * 소요 시간 = 두 역의 직선거리 ÷ 같은 호선 시각표 구간의 평균 속도.
 * 시각표로 만든 구간이 있으면 추정 제외
 */
final class EstimatedRideEdges {

	/** 호선 → 시각표가 없는 구간의 역 순서 (첫 역은 본선 역). KRIC 노선정보는 본선과 지선의 순서가 섞여 있어 직접 작성 */
	static final Map<String, List<List<String>>> NO_TIMETABLE = Map.of(
		"2호선", List.of(
			List.of("성수", "용답", "신답", "용두", "신설동"),
			List.of("신도림", "도림천", "양천구청", "신정네거리", "까치산"))
	);

	private EstimatedRideEdges() {
	}

	/** stationIds: 역 이름 → 역 ID, coordinates: 역 ID → 좌표. 결과는 양방향, 열차 수 0 */
	static List<RideEdge> estimate(String line, List<RideEdge> timetableEdges, Map<String, Long> stationIds,
		Map<Long, LatLng> coordinates) {
		List<List<String>> sections = NO_TIMETABLE.getOrDefault(line, List.of());
		if (sections.isEmpty()) {
			return List.of();
		}
		double metersPerMinute = averageSpeed(line, timetableEdges, coordinates);

		Set<String> existing = new HashSet<>();
		timetableEdges.forEach(edge -> existing.add(edge.fromStationId() + ">" + edge.toStationId()));
		List<RideEdge> estimated = new ArrayList<>();
		for (List<String> section : sections) {
			for (int i = 0; i + 1 < section.size(); i++) {
				long a = stationId(line, section.get(i), stationIds);
				long b = stationId(line, section.get(i + 1), stationIds);
				double meters = coordinates.get(a).distanceMetersTo(coordinates.get(b));
				BigDecimal minutes = BigDecimal.valueOf(meters / metersPerMinute).setScale(2, RoundingMode.HALF_UP);
				if (!existing.contains(a + ">" + b)) {
					estimated.add(new RideEdge(a, b, minutes, 0));
				}
				if (!existing.contains(b + ">" + a)) {
					estimated.add(new RideEdge(b, a, minutes, 0));
				}
			}
		}
		return estimated;
	}

	/** 직선거리 합 ÷ 시간 합 (미터/분) */
	static double averageSpeed(String line, List<RideEdge> edges, Map<Long, LatLng> coordinates) {
		double meters = 0;
		double minutes = 0;
		for (RideEdge edge : edges) {
			meters += coordinates.get(edge.fromStationId()).distanceMetersTo(coordinates.get(edge.toStationId()));
			minutes += edge.minutes().doubleValue();
		}
		if (minutes <= 0) {
			throw new IllegalStateException(line + "에 시각표 구간이 없어 평균 속도를 계산할 수 없습니다.");
		}
		return meters / minutes;
	}

	private static long stationId(String line, String name, Map<String, Long> stationIds) {
		Long id = stationIds.get(name);
		if (id == null) {
			throw new IllegalStateException("시각표 없는 구간을 추정할 역이 없습니다: " + line + " " + name);
		}
		return id;
	}
}
