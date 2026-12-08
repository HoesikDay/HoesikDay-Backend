package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.transit.loader.RideEdgeBuilder.RideEdge;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * KRIC 시각표가 없는 구간을 좌표 거리로 추정한다.
 * <p>
 * 2호선 지선(성수~신설동, 신도림~까치산)은 KRIC 노선정보에는 있지만 시각표가 없다 (역 코드를 바꿔도 평일·휴일 모두 0건, 2026-12 확인).
 * 노선정보의 역 순서는 본선과 지선이 섞여 있어(순서 35에 뚝섬과 용답) 이웃 역을 정할 수 없으므로, 지선의 역 순서는 아래 표로 적는다.
 * <p>
 * 소요 시간 = 두 역의 직선거리 ÷ 같은 호선 시각표 구간들의 평균 속도(직선거리 합 ÷ 시간 합).
 * 평균 속도도 직선거리로 재므로 선로가 휘는 정도와 정차 시간이 함께 들어간다.
 * 시각표로 이미 만든 구간이 있으면 추정하지 않는다 (KRIC에 시각표가 생기면 자연히 시각표 값을 쓴다).
 */
final class EstimatedRideEdges {

	/** 호선 → 시각표가 없는 구간의 역 순서 (첫 역은 시각표가 있는 본선 역) */
	static final Map<String, List<List<String>>> NO_TIMETABLE = Map.of(
		"2호선", List.of(
			List.of("성수", "용답", "신답", "용두", "신설동"),
			List.of("신도림", "도림천", "양천구청", "신정네거리", "까치산"))
	);

	private static final double EARTH_RADIUS_METERS = 6_371_000;

	private EstimatedRideEdges() {
	}

	/**
	 * @param line          호선
	 * @param timetableEdges 이 호선의 시각표 구간 (평균 속도 계산용)
	 * @param stationIds    이 호선의 역 이름 → 역 ID
	 * @param coordinates   역 ID → 좌표
	 * @return 추정한 구간 (양방향, 열차 수 0)
	 */
	static List<RideEdge> estimate(String line, List<RideEdge> timetableEdges, Map<String, Long> stationIds,
		Map<Long, Coordinate> coordinates) {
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
				BigDecimal minutes = BigDecimal.valueOf(distance(coordinates.get(a), coordinates.get(b)) / metersPerMinute)
					.setScale(2, RoundingMode.HALF_UP);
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

	/** 시각표 구간들의 직선거리 합 ÷ 시간 합 (미터/분) */
	static double averageSpeed(String line, List<RideEdge> edges, Map<Long, Coordinate> coordinates) {
		double meters = 0;
		double minutes = 0;
		for (RideEdge edge : edges) {
			meters += distance(coordinates.get(edge.fromStationId()), coordinates.get(edge.toStationId()));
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

	/** 두 좌표의 지구 위 직선거리 (미터, 하버사인) */
	static double distance(Coordinate from, Coordinate to) {
		double lat1 = Math.toRadians(from.latitude());
		double lat2 = Math.toRadians(to.latitude());
		double dLat = lat2 - lat1;
		double dLng = Math.toRadians(to.longitude() - from.longitude());
		double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
			+ Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
		return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(h));
	}

	/** 역 좌표 (WGS84) */
	record Coordinate(double latitude, double longitude) {
	}
}
