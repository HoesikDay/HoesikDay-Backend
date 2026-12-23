package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.transit.loader.RideEdgeBuilder.TrainStop;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 한 노선의 정차를 열차 연결(한 역 출발 → 다음 정차역 도착)로 변환, 막차 계산용.
 * 막차는 실제 열차로 계산하므로 RideEdgeBuilder와 달리 급행이 역을 건너뛴 연결도 유지.
 * 시각이 뒤바뀐 열차의 연결을 막기 위해, 열차가 MIN_TRAINS편 이상이거나 구간 적재가 인정한 연결만 사용
 */
final class TrainConnectionBuilder {

	/** 연속 정차 사이가 이보다 길면 다른 운행으로 구분 (같은 번호를 하루에 재사용하는 경우) */
	private static final int MAX_GAP_SECONDS = 30 * 60;

	private TrainConnectionBuilder() {
	}

	/**
	 * rideEdges: 구간 적재가 인정한 구간 (열차가 적어도 유지).
	 * firstTrip: 이 노선의 첫 운행 번호 (노선끼리 번호가 겹치지 않도록 이어서 부여)
	 */
	static Result build(List<TrainStop> stops, Set<StationPair> rideEdges, int firstTrip) {
		Map<String, List<Visit>> byTrain = new LinkedHashMap<>();
		for (TrainStop stop : stops) {
			Integer arrival = RideEdgeBuilder.serviceSeconds(stop.arrival() != null ? stop.arrival() : stop.departure());
			Integer departure = RideEdgeBuilder.serviceSeconds(
				stop.departure() != null ? stop.departure() : stop.arrival());
			if (arrival == null || departure == null) {
				continue;
			}
			byTrain.computeIfAbsent(stop.trainNo(), no -> new ArrayList<>())
				.add(new Visit(stop.stationId(), arrival, Math.max(arrival, departure)));
		}

		List<Connection> candidates = new ArrayList<>();
		int trip = firstTrip;
		for (List<Visit> visits : byTrain.values()) {
			visits.sort(Comparator.comparingInt(Visit::departure));
			for (List<Visit> run : splitRuns(visits)) {
				for (int i = 0; i + 1 < run.size(); i++) {
					Visit from = run.get(i);
					Visit to = run.get(i + 1);
					if (to.arrival() >= from.departure()) {
						candidates.add(new Connection(trip, from.stationId(), from.departure(), to.stationId(),
							to.arrival()));
					}
				}
				trip++;
			}
		}

		// 두 역을 잇는 운행 수 (한 운행이 같은 두 역을 두 번 이으면 한 번만 계산)
		Map<StationPair, Set<Integer>> trips = new HashMap<>();
		candidates.forEach(connection -> trips.computeIfAbsent(connection.pair(), pair -> new HashSet<>())
			.add(connection.trip()));
		List<Connection> connections = new ArrayList<>();
		List<Connection> dropped = new ArrayList<>();
		for (Connection connection : candidates) {
			boolean trusted = trips.get(connection.pair()).size() >= RideEdgeBuilder.MIN_TRAINS
				|| rideEdges.contains(connection.pair());
			(trusted ? connections : dropped).add(connection);
		}
		return new Result(connections, dropped, trip);
	}

	/** 같은 열차 번호라도 시간이 크게 벌어지면 다른 운행으로 구분, 연달아 나온 같은 역은 한 정차로 병합 */
	private static List<List<Visit>> splitRuns(List<Visit> visits) {
		List<List<Visit>> runs = new ArrayList<>();
		List<Visit> current = new ArrayList<>();
		for (Visit visit : visits) {
			if (!current.isEmpty()) {
				Visit last = current.getLast();
				if (visit.arrival() - last.departure() > MAX_GAP_SECONDS) {
					runs.add(current);
					current = new ArrayList<>();
				} else if (visit.stationId() == last.stationId()) {
					// 운영기관 경계 등: 먼저 도착한 시각과 나중에 떠나는 시각 사용
					current.set(current.size() - 1,
						new Visit(last.stationId(), last.arrival(), Math.max(last.departure(), visit.departure())));
					continue;
				}
			}
			current.add(visit);
		}
		if (!current.isEmpty()) {
			runs.add(current);
		}
		return runs;
	}

	/** dropped: 열차가 적어 제외한 연결 (시각표 오류 확인용), nextTrip: 다음 노선이 쓸 운행 번호 */
	record Result(List<Connection> connections, List<Connection> dropped, int nextTrip) {
	}

	/** departureSeconds: 운행일 기준 초 (03시 전은 24시간 추가) */
	record Connection(int trip, long fromStationId, int departureSeconds, long toStationId, int arrivalSeconds) {

		StationPair pair() {
			return new StationPair(fromStationId, toStationId);
		}
	}

	record StationPair(long fromStationId, long toStationId) {
	}

	private record Visit(long stationId, int arrival, int departure) {
	}
}
