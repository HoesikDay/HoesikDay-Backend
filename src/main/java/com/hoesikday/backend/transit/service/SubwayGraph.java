package com.hoesikday.backend.transit.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.PriorityQueue;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 지하철 그래프 (역 = 노드, subway_edges = 방향 있는 간선)를 메모리에 두고 최단 시간을 계산한다.
 * <ul>
 *   <li>역 약 770개·구간 약 1,800개라 메모리에 다 올려도 작다. 요청마다 DB에서 읽지 않는다</li>
 *   <li>서버가 뜰 때 한 번 읽는다. 구간을 다시 적재(load-subway-edges)했으면 서버를 다시 켜야 반영된다</li>
 *   <li>역 묶음(이름·지역이 같은 역, 호선만 다름)의 어느 노선에서든 출발·도착할 수 있다:
 *       출발 묶음의 모든 역을 0분에서 시작하고, 도착은 묶음의 역 중 가장 빠른 값을 쓴다</li>
 *   <li>한 출발 묶음에서 다익스트라를 한 번 돌리면 모든 역까지의 시간이 나온다 ({@link Reach})</li>
 * </ul>
 * 구간에는 방향이 있다 (6호선 응암 순환은 한 방향으로만 돈다). 그래서 "여러 장소 → 한 집" 시간은
 * 간선을 뒤집은 그래프에서 집을 출발점으로 한 번 계산한다 ({@link #to}).
 */
@Slf4j
@Component
public class SubwayGraph {

	private static final String STATIONS_SQL = "SELECT id, name, region FROM subway_stations";
	private static final String EDGES_SQL = "SELECT from_station_id, to_station_id, minutes FROM subway_edges";

	private final JdbcTemplate jdbcTemplate;

	/** 다시 읽을 때 통째로 바꾼다 (읽는 중인 요청은 이전 그래프로 끝난다) */
	private volatile Snapshot snapshot = Snapshot.EMPTY;

	public SubwayGraph(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void onReady() {
		reload();
	}

	/** DB의 역·구간을 다시 읽는다 (서버 시작 시, 테스트에서 데이터를 넣은 뒤) */
	public void reload() {
		Map<Long, Integer> index = new HashMap<>();
		List<String> groupKeys = new ArrayList<>();
		jdbcTemplate.query(STATIONS_SQL, rs -> {
			index.put(rs.getLong("id"), index.size());
			groupKeys.add(rs.getString("name") + "|" + rs.getString("region"));
		});
		int size = index.size();

		// 역 묶음: 같은 이름·지역의 역 번호들
		Map<String, List<Integer>> groupsByKey = new HashMap<>();
		for (int node = 0; node < size; node++) {
			groupsByKey.computeIfAbsent(groupKeys.get(node), key -> new ArrayList<>()).add(node);
		}
		int[][] groups = new int[size][];
		for (List<Integer> members : groupsByKey.values()) {
			int[] group = members.stream().mapToInt(Integer::intValue).toArray();
			for (int node : group) {
				groups[node] = group;
			}
		}

		List<List<Edge>> forward = emptyLists(size);
		List<List<Edge>> backward = emptyLists(size);
		int[] edges = {0};
		jdbcTemplate.query(EDGES_SQL, rs -> {
			Integer from = index.get(rs.getLong("from_station_id"));
			Integer to = index.get(rs.getLong("to_station_id"));
			double minutes = rs.getBigDecimal("minutes").doubleValue();
			forward.get(from).add(new Edge(to, minutes));
			backward.get(to).add(new Edge(from, minutes));
			edges[0]++;
		});

		snapshot = new Snapshot(index, groups, toArrays(forward), toArrays(backward));
		log.info("지하철 그래프를 읽었습니다: 역 {}개, 구간 {}개", size, edges[0]);
	}

	/** 이 역(묶음)에서 출발해 각 역까지 걸리는 시간 */
	public Reach from(long stationId) {
		return search(stationId, true);
	}

	/** 각 역에서 출발해 이 역(묶음)까지 오는 시간 (간선을 뒤집어 계산한다) */
	public Reach to(long stationId) {
		return search(stationId, false);
	}

	private Reach search(long stationId, boolean forward) {
		Snapshot graph = snapshot;
		double[] minutes = new double[graph.size()];
		Arrays.fill(minutes, Double.POSITIVE_INFINITY);
		Integer start = graph.index().get(stationId);
		if (start == null) {
			return new Reach(graph, minutes);
		}

		Edge[][] adjacency = forward ? graph.forward() : graph.backward();
		PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
		for (int node : graph.groups()[start]) {
			minutes[node] = 0;
			queue.add(new double[] {0, node});
		}
		while (!queue.isEmpty()) {
			double[] current = queue.poll();
			int node = (int) current[1];
			if (current[0] > minutes[node]) {
				continue;
			}
			for (Edge edge : adjacency[node]) {
				double next = current[0] + edge.minutes();
				if (next < minutes[edge.node()]) {
					minutes[edge.node()] = next;
					queue.add(new double[] {next, edge.node()});
				}
			}
		}
		return new Reach(graph, minutes);
	}

	private static List<List<Edge>> emptyLists(int size) {
		List<List<Edge>> lists = new ArrayList<>(size);
		for (int i = 0; i < size; i++) {
			lists.add(new ArrayList<>());
		}
		return lists;
	}

	private static Edge[][] toArrays(List<List<Edge>> lists) {
		return lists.stream().map(list -> list.toArray(Edge[]::new)).toArray(Edge[][]::new);
	}

	/**
	 * 한 번의 계산 결과: 출발(또는 도착) 묶음과 각 역 사이의 최단 시간
	 */
	public static final class Reach {

		private final Snapshot graph;
		private final double[] minutes;

		private Reach(Snapshot graph, double[] minutes) {
			this.graph = graph;
			this.minutes = minutes;
		}

		/**
		 * 이 역(묶음)까지의 최단 시간 (분). 묶음의 역 중 가장 빠른 값이다.
		 *
		 * @return 그래프에 없는 역이거나 지하철로 이어지지 않으면 빈 값
		 */
		public OptionalDouble minutes(long stationId) {
			Integer node = graph.index().get(stationId);
			if (node == null) {
				return OptionalDouble.empty();
			}
			double best = Double.POSITIVE_INFINITY;
			for (int member : graph.groups()[node]) {
				best = Math.min(best, minutes[member]);
			}
			return Double.isInfinite(best) ? OptionalDouble.empty() : OptionalDouble.of(best);
		}
	}

	private record Edge(int node, double minutes) {
	}

	/**
	 * 읽어 둔 그래프. 역은 0부터 번호를 매긴다
	 *
	 * @param index    역 ID → 번호
	 * @param groups   번호 → 같은 묶음의 번호들
	 * @param forward  번호 → 나가는 구간
	 * @param backward 번호 → 들어오는 구간 (뒤집은 그래프)
	 */
	private record Snapshot(Map<Long, Integer> index, int[][] groups, Edge[][] forward, Edge[][] backward) {

		static final Snapshot EMPTY = new Snapshot(Map.of(), new int[0][], new Edge[0][], new Edge[0][]);

		int size() {
			return groups.length;
		}
	}
}
