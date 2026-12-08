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
 * 한 노선의 시각표 정차를 열차 연결(한 열차가 한 역을 떠나 다음 정차역에 닿는 것)로 바꾼다. 막차 계산에 쓴다.
 * <ol>
 *   <li>같은 열차 번호의 정차를 시각순으로 잇는다. 시간이 30분 넘게 벌어지면 다른 운행으로 끊는다
 *       (구간 적재 {@link RideEdgeBuilder}와 같은 규칙)</li>
 *   <li>연결은 앞 정차의 출발 시각 → 다음 정차의 도착 시각이다. 급행처럼 역을 건너뛴 연결도 그대로 둔다:
 *       막차는 실제 열차로 계산해야 하므로 구간 그래프와 달리 건너뛴 연결이 필요하다</li>
 *   <li>시각이 뒤바뀐 열차(5호선 5056)가 만든 있을 수 없는 연결은 뺀다: 같은 두 역을 잇는 열차가
 *       {@value RideEdgeBuilder#MIN_TRAINS}편 이상이거나, 구간 적재가 인정한 구간이어야 남긴다
 *       (하루 몇 편만 다니는 실제 구간도 구간 적재가 살린다)</li>
 * </ol>
 */
final class TrainConnectionBuilder {

	/** 한 열차의 연속 정차 사이가 이보다 길면 다른 운행으로 끊는다 (같은 번호를 하루에 다시 쓰는 경우) */
	private static final int MAX_GAP_SECONDS = 30 * 60;

	private TrainConnectionBuilder() {
	}

	/**
	 * @param stops      한 노선의 정차 (역은 이미 우리 역 ID로 바꾼 것)
	 * @param rideEdges  구간 적재가 인정한 출발역→도착역 (열차가 적어도 남길 연결)
	 * @param firstTrip  이 노선 첫 운행에 매길 번호 (노선끼리 운행 번호가 겹치지 않게)
	 * @return 연결과 다음 노선이 쓸 운행 번호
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

		// 두 역을 잇는 운행 수 (한 운행이 같은 두 역을 두 번 이으면 한 번만 센다)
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

	/** 같은 열차 번호라도 시간이 크게 벌어지면 다른 운행이다. 같은 역이 연달아 나오면 한 정차로 합친다 */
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
					// 운영기관 경계 등: 먼저 도착한 시각과 나중에 떠나는 시각을 쓴다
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

	/**
	 * @param connections 남긴 연결
	 * @param dropped     열차가 적고 구간 적재도 인정하지 않아 뺀 연결 (시각표 오류일 수 있음)
	 * @param nextTrip    다음 노선이 쓸 운행 번호
	 */
	record Result(List<Connection> connections, List<Connection> dropped, int nextTrip) {
	}

	/**
	 * train_connections 한 줄 (요일 구분은 넣을 때 붙인다)
	 *
	 * @param departureSeconds 운행일 기준 초 (03시 전은 24시간을 더한다)
	 */
	record Connection(int trip, long fromStationId, int departureSeconds, long toStationId, int arrivalSeconds) {

		StationPair pair() {
			return new StationPair(fromStationId, toStationId);
		}
	}

	/** 출발역 → 도착역 */
	record StationPair(long fromStationId, long toStationId) {
	}

	private record Visit(long stationId, int arrival, int departure) {
	}
}
