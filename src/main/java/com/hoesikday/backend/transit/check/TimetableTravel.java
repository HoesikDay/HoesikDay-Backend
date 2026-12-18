package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.transit.entity.DayType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * 실제 열차 시각표(train_connections)로 "역에 이 시각에 닿으면 도착역에 언제 닿는지"를 계산한다 (Connection Scan, 가장 이른 도착).
 * <ul>
 *   <li>연결(한 열차가 한 역을 떠나 다음 역에 닿는 것)을 출발 시각 순으로 훑는다. 탈 수 있는 연결이면 도착역의 가장 이른 시각을 줄인다</li>
 *   <li>급행도 시각표에 그대로 들어 있어, 급행을 기다릴지 일반열차를 탈지가 실제 시각으로 정해진다</li>
 *   <li>갈아타기는 막차 계산({@code LastTrainCalculator})과 같다: 같은 역(같은 노선)은 바로, 역 묶음(호선만 다른 같은 역)은 환승 시간</li>
 *   <li>역에 닿는 시각을 1분씩 옮겨 가며 평균을 낸다: 열차가 언제 오는지 모르고 역에 가는 사람의 평균 대기가 들어간다</li>
 * </ul>
 * 시각은 운행일 0시부터의 초다 (자정을 넘긴 열차는 86400보다 크다).
 */
final class TimetableTravel {

	private final Map<Long, Integer> index;
	private final int[][] groups;
	private final Map<DayType, Timetable> timetables;
	private final int transferSeconds;

	/**
	 * @param stations    역 ID와 묶음 키(이름|지역)
	 * @param connections 요일 구분마다 {trip, 출발역 ID, 출발 초, 도착역 ID, 도착 초}
	 */
	TimetableTravel(List<Station> stations, Map<DayType, List<long[]>> connections, int transferSeconds) {
		this.index = new HashMap<>();
		Map<String, List<Integer>> byKey = new HashMap<>();
		for (Station station : stations) {
			int node = index.size();
			index.put(station.id(), node);
			byKey.computeIfAbsent(station.groupKey(), key -> new ArrayList<>()).add(node);
		}
		this.groups = new int[stations.size()][];
		for (List<Integer> members : byKey.values()) {
			int[] group = members.stream().mapToInt(Integer::intValue).toArray();
			for (int node : group) {
				groups[node] = group;
			}
		}
		this.timetables = new EnumMap<>(DayType.class);
		for (DayType dayType : DayType.values()) {
			timetables.put(dayType, Timetable.of(connections.getOrDefault(dayType, List.of()), index));
		}
		this.transferSeconds = transferSeconds;
	}

	/**
	 * 역에 닿는 시각을 {@code stationArrival}부터 1분씩 {@code windowMinutes}번 옮겨, 도착역에 닿기까지 걸린 시간(대기 포함)의 평균.
	 *
	 * @return 평균 분과 계산된 횟수. 한 번도 갈 수 없으면(시각표 없는 역, 막차 뒤) 빈 값
	 */
	Average averageMinutes(long fromStationId, long toStationId, DayType dayType, int stationArrival,
		int windowMinutes) {
		Integer from = index.get(fromStationId);
		Integer to = index.get(toStationId);
		if (from == null || to == null) {
			return Average.EMPTY;
		}
		Timetable timetable = timetables.get(dayType);
		if (timetable.size() == 0) {
			timetable = timetables.get(DayType.WEEKDAY);
		}
		double sum = 0;
		int count = 0;
		for (int minute = 0; minute < windowMinutes; minute++) {
			int start = stationArrival + minute * 60;
			int arrival = earliestArrival(timetable, from, to, start);
			if (arrival != Integer.MAX_VALUE) {
				sum += (arrival - start) / 60.0;
				count++;
			}
		}
		return count == 0 ? Average.EMPTY : new Average(OptionalDouble.of(sum / count), count);
	}

	/** @return 도착 묶음에 가장 일찍 닿는 시각. 갈 수 없으면 Integer.MAX_VALUE */
	private int earliestArrival(Timetable timetable, int from, int to, int start) {
		if (groups[from] == groups[to]) {
			return start;
		}
		int[] earliest = new int[groups.length];
		Arrays.fill(earliest, Integer.MAX_VALUE);
		for (int member : groups[from]) {
			earliest[member] = start;
		}
		boolean[] target = new boolean[groups.length];
		for (int member : groups[to]) {
			target[member] = true;
		}
		boolean[] onTrip = new boolean[timetable.trips()];
		int best = Integer.MAX_VALUE;

		for (int i = timetable.firstDepartingAtOrAfter(start); i < timetable.size(); i++) {
			int departure = timetable.departure()[i];
			if (departure >= best) {
				break;
			}
			int trip = timetable.trip()[i];
			int connectionFrom = timetable.from()[i];
			// 이미 탄 열차이거나, 출발 전에 이 역에 와 있으면 탈 수 있다
			if (!onTrip[trip] && earliest[connectionFrom] > departure) {
				continue;
			}
			onTrip[trip] = true;
			int connectionTo = timetable.to()[i];
			int arrival = timetable.arrival()[i];
			if (arrival < earliest[connectionTo]) {
				earliest[connectionTo] = arrival;
				for (int member : groups[connectionTo]) {
					if (member != connectionTo) {
						earliest[member] = Math.min(earliest[member], arrival + transferSeconds);
					}
				}
				if (target[connectionTo]) {
					best = Math.min(best, arrival);
				}
			}
		}
		return best;
	}

	/** @param groupKey 같은 이름·지역이면 같은 묶음 (이름|지역) */
	record Station(long id, String groupKey) {
	}

	/** @param count 평균에 들어간 횟수 (창 안에서 갈 수 있었던 출발 수) */
	record Average(OptionalDouble minutes, int count) {

		static final Average EMPTY = new Average(OptionalDouble.empty(), 0);
	}

	/** 한 요일 구분의 연결을 출발 시각 순으로 정렬해 열(column)마다 배열로 둔다 */
	private record Timetable(int[] trip, int[] from, int[] departure, int[] to, int[] arrival, int trips) {

		static Timetable of(List<long[]> rows, Map<Long, Integer> index) {
			List<int[]> kept = new ArrayList<>();
			Map<Long, Integer> tripNumbers = new HashMap<>();
			for (long[] row : rows) {
				Integer from = index.get(row[1]);
				Integer to = index.get(row[3]);
				if (from == null || to == null) {
					continue;
				}
				int trip = tripNumbers.computeIfAbsent(row[0], key -> tripNumbers.size());
				kept.add(new int[] {trip, from, (int) row[2], to, (int) row[4]});
			}
			kept.sort(Comparator.comparingInt(row -> row[2]));
			int size = kept.size();
			int[] trip = new int[size];
			int[] from = new int[size];
			int[] departure = new int[size];
			int[] to = new int[size];
			int[] arrival = new int[size];
			for (int i = 0; i < size; i++) {
				int[] row = kept.get(i);
				trip[i] = row[0];
				from[i] = row[1];
				departure[i] = row[2];
				to[i] = row[3];
				arrival[i] = row[4];
			}
			return new Timetable(trip, from, departure, to, arrival, tripNumbers.size());
		}

		int size() {
			return trip.length;
		}

		/** 출발 시각이 start 이상인 첫 연결 (이분 탐색) */
		int firstDepartingAtOrAfter(int start) {
			int low = 0;
			int high = departure.length;
			while (low < high) {
				int middle = (low + high) >>> 1;
				if (departure[middle] < start) {
					low = middle + 1;
				} else {
					high = middle;
				}
			}
			return low;
		}
	}
}
