package com.hoesikday.backend.transit.service;

import com.hoesikday.backend.transit.entity.DayType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 실제 시각표(train_connections)로 집 역까지 갈 수 있는 막차 출발 시각 계산.
 * Connection Scan: 연결을 출발이 늦은 것부터 훑으며, 역마다 집에 갈 수 있는 가장 늦은 출발 시각 기록.
 * 같은 역에서는 바로, 같은 이름·지역의 다른 노선은 환승 시간을 더해 환승. 역까지 걷는 시간은 제외.
 * 시각표는 서버 시작 시 메모리에 올리므로, 다시 적재하면 서버 재시작 필요
 */
@Slf4j
@Component
public class LastTrainCalculator {

	private static final String STATIONS_SQL = "SELECT id, name, region FROM subway_stations";
	private static final String CONNECTIONS_SQL = """
		SELECT day_type, trip, from_station_id, departure_seconds, to_station_id, arrival_seconds
		  FROM train_connections
		""";

	private final JdbcTemplate jdbcTemplate;
	private final int transferSeconds;

	/** 다시 읽을 때 통째로 교체 (계산 중인 요청은 이전 시각표 사용) */
	private volatile Snapshot snapshot = Snapshot.EMPTY;

	public LastTrainCalculator(JdbcTemplate jdbcTemplate,
		@Value("${subway.transfer-minutes:4}") int transferMinutes) {
		this.jdbcTemplate = jdbcTemplate;
		this.transferSeconds = transferMinutes * 60;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void onReady() {
		reload();
	}

	/** DB의 역·열차 연결 다시 읽기 (서버 시작 시, 테스트에서 데이터를 넣은 뒤) */
	public void reload() {
		Map<Long, Integer> index = new HashMap<>();
		List<String> groupKeys = new ArrayList<>();
		jdbcTemplate.query(STATIONS_SQL, rs -> {
			index.put(rs.getLong("id"), index.size());
			groupKeys.add(rs.getString("name") + "|" + rs.getString("region"));
		});
		int[][] groups = groups(groupKeys);

		Map<DayType, List<int[]>> rows = new EnumMap<>(DayType.class);
		for (DayType dayType : DayType.values()) {
			rows.put(dayType, new ArrayList<>());
		}
		jdbcTemplate.query(CONNECTIONS_SQL, rs -> {
			Integer from = index.get(rs.getLong("from_station_id"));
			Integer to = index.get(rs.getLong("to_station_id"));
			if (from == null || to == null) {
				return;
			}
			rows.get(DayType.valueOf(rs.getString("day_type"))).add(new int[] {
				rs.getInt("trip"), from, rs.getInt("departure_seconds"), to, rs.getInt("arrival_seconds")});
		});

		Map<DayType, Timetable> timetables = new EnumMap<>(DayType.class);
		rows.forEach((dayType, dayRows) -> timetables.put(dayType, Timetable.of(dayRows)));
		snapshot = new Snapshot(index, groups, timetables);
		log.info("열차 시각표를 읽었습니다: 평일 연결 {}개, 휴일 연결 {}개",
			timetables.get(DayType.WEEKDAY).size(), timetables.get(DayType.HOLIDAY).size());
	}

	/**
	 * 출발 역 ID → 막차 출발 시각 (운행일 0시부터의 초, 자정을 넘으면 86400보다 큼).
	 * 집과 같은 역이거나, 오늘 안에 갈 수 없거나, 시각표에 없는 역은 결과에서 제외.
	 * 휴일 시각표가 없으면 평일 시각표 사용
	 */
	public Map<Long, Integer> lastDepartures(long homeStationId, DayType dayType, Collection<Long> stationIds) {
		Snapshot data = snapshot;
		Integer home = data.index().get(homeStationId);
		if (home == null) {
			return Map.of();
		}
		Timetable timetable = data.timetables().get(dayType);
		if (timetable.size() == 0) {
			timetable = data.timetables().get(DayType.WEEKDAY);
		}

		// 집과 같은 묶음은 지하철을 탈 필요가 없어 제외
		int[] groupOf = new int[data.size()];
		Arrays.fill(groupOf, -1);
		List<Long> targets = new ArrayList<>();
		for (Long stationId : stationIds) {
			Integer node = data.index().get(stationId);
			if (node == null || groupOf[node] >= 0 || data.groups()[node] == data.groups()[home]) {
				continue;
			}
			for (int member : data.groups()[node]) {
				groupOf[member] = targets.size();
			}
			targets.add(stationId);
		}
		if (targets.isEmpty()) {
			return Map.of();
		}

		int[] departures = scan(data, timetable, home, groupOf, targets.size());
		Map<Long, Integer> result = new HashMap<>();
		for (Long stationId : stationIds) {
			Integer node = data.index().get(stationId);
			if (node != null && groupOf[node] >= 0 && departures[groupOf[node]] != Integer.MIN_VALUE) {
				result.put(stationId, departures[groupOf[node]]);
			}
		}
		return result;
	}

	/** 찾을 묶음 번호 → 막차 출발 시각 (없으면 Integer.MIN_VALUE) */
	private int[] scan(Snapshot data, Timetable timetable, int home, int[] groupOf, int targetCount) {
		// latest[역] = 이 역에서 열차를 타면 집에 갈 수 있는 가장 늦은 시각
		int[] latest = new int[data.size()];
		Arrays.fill(latest, Integer.MIN_VALUE);
		for (int member : data.groups()[home]) {
			latest[member] = Integer.MAX_VALUE;
		}
		boolean[] tripReaches = new boolean[timetable.trips()];
		int[] departures = new int[targetCount];
		Arrays.fill(departures, Integer.MIN_VALUE);
		int remaining = targetCount;

		for (int i = 0; i < timetable.size(); i++) {
			int trip = timetable.trip()[i];
			int to = timetable.to()[i];
			// 이 열차를 계속 타거나 도착역에서 갈아타면 집에 갈 수 있는 경우
			if (!tripReaches[trip] && timetable.arrival()[i] > latest[to]) {
				continue;
			}
			tripReaches[trip] = true;
			int from = timetable.from()[i];
			int departure = timetable.departure()[i];
			if (departure > latest[from]) {
				latest[from] = departure;
				// 같은 묶음의 다른 노선에서 환승해 이 열차를 타는 경우
				for (int member : data.groups()[from]) {
					if (member != from) {
						latest[member] = Math.max(latest[member], departure - transferSeconds);
					}
				}
			}
			int target = groupOf[from];
			if (target >= 0 && departures[target] == Integer.MIN_VALUE) {
				departures[target] = departure;
				if (--remaining == 0) {
					break;
				}
			}
		}
		return departures;
	}

	private static int[][] groups(List<String> groupKeys) {
		Map<String, List<Integer>> byKey = new HashMap<>();
		for (int node = 0; node < groupKeys.size(); node++) {
			byKey.computeIfAbsent(groupKeys.get(node), key -> new ArrayList<>()).add(node);
		}
		int[][] groups = new int[groupKeys.size()][];
		for (List<Integer> members : byKey.values()) {
			int[] group = members.stream().mapToInt(Integer::intValue).toArray();
			for (int node : group) {
				groups[node] = group;
			}
		}
		return groups;
	}

	/** 한 요일의 연결을 출발이 늦은 순으로 정렬해 열(column)별 배열로 저장 */
	private record Timetable(int[] trip, int[] from, int[] departure, int[] to, int[] arrival, int trips) {

		static Timetable of(List<int[]> rows) {
			rows.sort(Comparator.comparingInt((int[] row) -> row[2]).reversed());
			int size = rows.size();
			int[] trip = new int[size];
			int[] from = new int[size];
			int[] departure = new int[size];
			int[] to = new int[size];
			int[] arrival = new int[size];
			int trips = 0;
			for (int i = 0; i < size; i++) {
				int[] row = rows.get(i);
				trip[i] = row[0];
				from[i] = row[1];
				departure[i] = row[2];
				to[i] = row[3];
				arrival[i] = row[4];
				trips = Math.max(trips, row[0] + 1);
			}
			return new Timetable(trip, from, departure, to, arrival, trips);
		}

		int size() {
			return trip.length;
		}
	}

	/** index: 역 ID → 번호, groups: 번호 → 같은 묶음의 번호들 */
	private record Snapshot(Map<Long, Integer> index, int[][] groups, Map<DayType, Timetable> timetables) {

		static final Snapshot EMPTY = new Snapshot(Map.of(), new int[0][], emptyTimetables());

		private static Map<DayType, Timetable> emptyTimetables() {
			Map<DayType, Timetable> timetables = new EnumMap<>(DayType.class);
			for (DayType dayType : DayType.values()) {
				timetables.put(dayType, Timetable.of(new ArrayList<>()));
			}
			return timetables;
		}

		int size() {
			return groups.length;
		}
	}
}
