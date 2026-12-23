package com.hoesikday.backend.transit.loader;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 같은 열차 번호의 정차를 시각순으로 이어 이동 구간(RIDE) 생성, 구간 시간은 열차들의 중앙값.
 * 급행처럼 역을 건너뛴 구간은 제외 (A→B 사이 역에 서는 열차가 있으면 이웃 역이 아님).
 * KRIC 시각표에 시각이 뒤바뀐 열차(5호선 5056)가 있어 MIN_TRAINS편 이상인 구간만 인정.
 * 단, 하루 몇 편뿐인 실제 구간(경의중앙선 문산→운천)은 그 구간으로만 이어지는 역이 있으면 유지
 */
final class RideEdgeBuilder {

	/** 이 시각 전은 다음 날로 처리 (막차는 자정을 넘겨 운행: 23:58 → 00:02) */
	private static final int SERVICE_DAY_START = 3 * 3600;

	/** 연속 정차 사이가 이보다 길면 다른 운행으로 구분 (같은 번호를 하루에 재사용하는 경우) */
	private static final int MAX_GAP_SECONDS = 30 * 60;

	/**
	 * 건너뛴 구간을 찾을 때 한 열차에서 확인할 정차 수.
	 * 급행이 건너뛰는 역 수보다 크고, 순환선(2호선 43역)이 한 바퀴 돌아 같은 구간을 다시 만나지 않을 만큼 작은 값
	 */
	private static final int MAX_SKIP_SPAN = 15;

	/** 구간·건너뛴 구간을 인정하는 최소 열차 수 (시각이 잘못된 열차 한두 편 제외용) */
	static final int MIN_TRAINS = 3;

	private RideEdgeBuilder() {
	}

	/** stops: 한 노선의 정차 (우리 역과 연결되지 않는 정차는 미리 제외). 구간은 방향마다 따로 생성 */
	static Result build(List<TrainStop> stops) {
		Map<String, List<Visit>> byTrain = new LinkedHashMap<>();
		for (TrainStop stop : stops) {
			Integer seconds = serviceSeconds(stop.departure() != null ? stop.departure() : stop.arrival());
			if (seconds == null) {
				continue;
			}
			byTrain.computeIfAbsent(stop.trainNo(), no -> new ArrayList<>()).add(new Visit(stop.stationId(), seconds));
		}

		Map<Pair, List<Integer>> samples = new LinkedHashMap<>();
		Map<Pair, Integer> skipped = new HashMap<>();
		for (List<Visit> visits : byTrain.values()) {
			visits.sort(Comparator.comparingInt(Visit::seconds));
			for (List<Visit> run : splitRuns(visits)) {
				collect(run, samples, skipped);
			}
		}

		List<RideEdge> edges = new ArrayList<>();
		List<RideEdge> few = new ArrayList<>();
		samples.forEach((pair, durations) -> {
			if (skipped.getOrDefault(pair, 0) >= MIN_TRAINS) {
				return;
			}
			RideEdge edge = new RideEdge(pair.from(), pair.to(), median(durations), durations.size());
			(durations.size() >= MIN_TRAINS ? edges : few).add(edge);
		});

		// 열차가 적어도 다른 구간으로 이어지지 않는 역을 연결하면 실제 구간으로 인정
		Set<Long> connected = new HashSet<>();
		edges.forEach(edge -> {
			connected.add(edge.fromStationId());
			connected.add(edge.toStationId());
		});
		List<RideEdge> rare = new ArrayList<>();
		for (RideEdge edge : few) {
			boolean onlyLink = !connected.contains(edge.fromStationId()) || !connected.contains(edge.toStationId());
			(onlyLink ? edges : rare).add(edge);
		}
		return new Result(edges, rare);
	}

	/** 같은 열차 번호라도 시간이 크게 벌어지면 다른 운행으로 구분 */
	private static List<List<Visit>> splitRuns(List<Visit> visits) {
		List<List<Visit>> runs = new ArrayList<>();
		List<Visit> current = new ArrayList<>();
		for (Visit visit : visits) {
			if (!current.isEmpty()) {
				Visit last = current.getLast();
				if (visit.seconds() - last.seconds() > MAX_GAP_SECONDS) {
					runs.add(current);
					current = new ArrayList<>();
				} else if (visit.stationId() == last.stationId()) {
					// 같은 역이 연달아 나오면(운영기관 경계 등) 한 번만 계산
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

	private static void collect(List<Visit> run, Map<Pair, List<Integer>> samples, Map<Pair, Integer> skipped) {
		// 열차 수를 세기 위해 한 운행에서 같은 건너뛴 구간은 한 번만 계산
		Set<Pair> skippedInRun = new HashSet<>();
		for (int i = 0; i + 1 < run.size(); i++) {
			Visit from = run.get(i);
			Visit next = run.get(i + 1);
			int duration = next.seconds() - from.seconds();
			if (duration > 0) {
				samples.computeIfAbsent(new Pair(from.stationId(), next.stationId()), pair -> new ArrayList<>())
					.add(duration);
			}
			// 이 열차가 from 다음에 사이 역을 거쳐 도착한 역: 다른 열차에 from→그 역 구간이 있어도 건너뛴 구간.
			// 같은 역이 다시 나오면 중단 (왕복 셔틀이나 순환이 같은 구간을 거꾸로 덮는 것 방지)
			Set<Long> seen = new HashSet<>();
			seen.add(from.stationId());
			seen.add(next.stationId());
			for (int j = i + 2; j < run.size() && j <= i + MAX_SKIP_SPAN; j++) {
				long stationId = run.get(j).stationId();
				if (!seen.add(stationId)) {
					break;
				}
				skippedInRun.add(new Pair(from.stationId(), stationId));
			}
		}
		skippedInRun.forEach(pair -> skipped.merge(pair, 1, Integer::sum));
	}

	/** HHMMSS → 운행일 기준 초 (03시 전은 다음 날), 형식이 틀리면 null */
	static Integer serviceSeconds(String hhmmss) {
		if (hhmmss == null || !hhmmss.matches("\\d{6}")) {
			return null;
		}
		int hours = Integer.parseInt(hhmmss.substring(0, 2));
		int minutes = Integer.parseInt(hhmmss.substring(2, 4));
		int seconds = Integer.parseInt(hhmmss.substring(4, 6));
		int total = hours * 3600 + minutes * 60 + seconds;
		return total < SERVICE_DAY_START ? total + 24 * 3600 : total;
	}

	/** 중앙값을 분으로 변환 (소수 둘째 자리) */
	private static BigDecimal median(List<Integer> durations) {
		List<Integer> sorted = durations.stream().sorted().toList();
		int size = sorted.size();
		double seconds = size % 2 == 1
			? sorted.get(size / 2)
			: (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
		return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
	}

	/** rare: 열차가 MIN_TRAINS편보다 적어 제외한 구간 (시각표 오류 확인용) */
	record Result(List<RideEdge> edges, List<RideEdge> rare) {
	}

	/** 우리 역 ID로 바꾼 정차. arrival, departure는 HHMMSS이고 null 가능, 출발 시각 우선 사용 */
	record TrainStop(String trainNo, long stationId, String arrival, String departure) {
	}

	/** minutes: 소요 시간(분) 중앙값, trains: 이 구간을 지난 열차 수 (확인용) */
	record RideEdge(long fromStationId, long toStationId, BigDecimal minutes, int trains) {
	}

	private record Visit(long stationId, int seconds) {
	}

	private record Pair(long from, long to) {
	}
}
