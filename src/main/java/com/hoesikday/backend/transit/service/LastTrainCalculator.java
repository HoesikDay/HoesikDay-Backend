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
 * 실제 열차 시각표(train_connections)로 "이 역에서 몇 시까지 타면 오늘 안에 집 역에 갈 수 있는지"(막차)를 계산한다.
 * <ul>
 *   <li>Connection Scan: 연결(한 열차가 한 역을 떠나 다음 역에 닿는 것)을 출발 시각이 늦은 것부터 훑는다.
 *       역마다 "이 시각까지 이 역에서 떠나면 집에 갈 수 있다"를 기록하고, 연결이 그 시각 전에 도착하거나 이미 집에 가는
 *       운행이면 그 연결의 출발 시각을 출발역에 기록한다. 한 번 훑으면 모든 역의 막차가 나온다</li>
 *   <li>갈아타기: 같은 역(같은 노선)에서는 도착한 시각에 바로 다른 열차를 탈 수 있다고 본다. 역 묶음(이름·지역이 같은
 *       다른 노선) 사이는 환승 시간(구간 적재와 같은 값)이 걸린다</li>
 *   <li>장소 역 묶음의 어느 노선이든 처음 기록된 출발 시각이 막차다 (늦은 것부터 훑으므로 처음 값이 가장 늦다).
 *       찾는 역의 막차가 모두 나오면 멈춘다</li>
 *   <li>연결 약 50만 개(평일·휴일)를 서버가 뜰 때 메모리에 올린다. 구간을 다시 적재했으면 서버를 다시 켜야 반영된다</li>
 * </ul>
 * 도보·출구에서 역까지 걷는 시간은 넣지 않는다. 2호선 지선(성수·신정지선)처럼 시각표가 없는 역은 막차를 알 수 없다.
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

	/** 다시 읽을 때 통째로 바꾼다 (계산 중인 요청은 이전 시각표로 끝난다) */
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

	/** DB의 역·열차 연결을 다시 읽는다 (서버 시작 시, 테스트에서 데이터를 넣은 뒤) */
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
	 * 여러 역(장소 후보)에서 한 집 역까지의 막차 출발 시각
	 *
	 * @param homeStationId 집 역 (묶음의 어느 노선으로 도착해도 된다)
	 * @param dayType       시각표 요일 구분. 휴일 연결을 적재하지 않았으면 평일 시각표를 쓴다
	 * @param stationIds    출발 역들
	 * @return 출발 역 ID → 막차 출발 시각(운행일 0시부터 초, 자정을 넘으면 86400보다 크다).
	 *     집과 같은 역 묶음이거나, 오늘 안에 갈 수 없거나, 시각표에 없는 역은 넣지 않는다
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

		// 찾을 묶음: 집과 같은 묶음은 지하철을 탈 필요가 없어 뺀다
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

	/** @return 찾을 묶음 번호 → 막차 출발 시각 (없으면 Integer.MIN_VALUE) */
	private int[] scan(Snapshot data, Timetable timetable, int home, int[] groupOf, int targetCount) {
		// latest[역] = 이 시각까지 이 역에서 열차를 타면 집에 갈 수 있다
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
			// 이 열차를 계속 타면 집에 가거나, 도착역에서 집 가는 열차로 갈아탈 수 있다
			if (!tripReaches[trip] && timetable.arrival()[i] > latest[to]) {
				continue;
			}
			tripReaches[trip] = true;
			int from = timetable.from()[i];
			int departure = timetable.departure()[i];
			if (departure > latest[from]) {
				latest[from] = departure;
				// 같은 묶음의 다른 노선에서 환승해 이 열차를 탈 수 있다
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

	/** 한 요일 구분의 연결을 출발 시각이 늦은 것부터 정렬해 열(column)마다 배열로 둔다 */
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

	/**
	 * @param index      역 ID → 번호
	 * @param groups     번호 → 같은 묶음의 번호들
	 * @param timetables 요일 구분 → 연결
	 */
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
