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
 * 지하철 그래프(역 = 노드, subway_edges = 방향 있는 간선)로 최단 시간 계산 (다익스트라).
 * 같은 이름·지역의 역은 어느 노선에서든 출발·도착 가능.
 * 역 약 770개로 작아 서버 시작 시 메모리에 올리므로, 구간을 다시 적재하면 서버 재시작 필요
 */
@Slf4j
@Component
public class SubwayGraph {

	private static final String STATIONS_SQL = "SELECT id, name, region FROM subway_stations";
	private static final String EDGES_SQL = "SELECT from_station_id, to_station_id, minutes FROM subway_edges";

	private final JdbcTemplate jdbcTemplate;

	/** 다시 읽을 때 통째로 교체 (읽는 중인 요청은 이전 그래프 사용) */
	private volatile Snapshot snapshot = Snapshot.EMPTY;

	public SubwayGraph(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void onReady() {
		reload();
	}

	/** DB의 역·구간 다시 읽기 (서버 시작 시, 테스트에서 데이터를 넣은 뒤) */
	public void reload() {
		Map<Long, Integer> index = new HashMap<>();
		List<String> groupKeys = new ArrayList<>();
		jdbcTemplate.query(STATIONS_SQL, rs -> {
			index.put(rs.getLong("id"), index.size());
			groupKeys.add(rs.getString("name") + "|" + rs.getString("region"));
		});
		int size = index.size();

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

	/** 이 역(묶음)에서 각 역까지 걸리는 시간 */
	public Reach from(long stationId) {
		return search(stationId, true);
	}

	/** 각 역에서 이 역(묶음)까지 걸리는 시간. 한 방향 구간(6호선 응암 순환)이 있어 간선을 뒤집어 계산 */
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

	/** 출발(또는 도착) 묶음과 각 역 사이의 최단 시간 */
	public static final class Reach {

		private final Snapshot graph;
		private final double[] minutes;

		private Reach(Snapshot graph, double[] minutes) {
			this.graph = graph;
			this.minutes = minutes;
		}

		/** 분 단위, 묶음의 역 중 가장 빠른 값. 그래프에 없거나 지하철로 이어지지 않으면 빈 값 */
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
	 * index: 역 ID → 번호, groups: 번호 → 같은 묶음의 번호들.
	 * forward: 번호 → 나가는 구간, backward: 번호 → 들어오는 구간
	 */
	private record Snapshot(Map<Long, Integer> index, int[][] groups, Edge[][] forward, Edge[][] backward) {

		static final Snapshot EMPTY = new Snapshot(Map.of(), new int[0][], new Edge[0][], new Edge[0][]);

		int size() {
			return groups.length;
		}
	}
}
