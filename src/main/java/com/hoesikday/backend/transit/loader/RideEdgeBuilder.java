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
 * 시각표(열차가 역에 서는 시각)로 열차 이동 구간(RIDE)을 만든다.
 * <ol>
 *   <li>같은 열차 번호의 정차를 시각순으로 늘어놓으면 그 열차가 지나는 역 순서가 된다 (시각표에는 방향·행선지가 없다)</li>
 *   <li>연속한 두 정차가 한 구간이다. 노선 순서가 아니라 열차 순서로 만들어 지선·순환선도 맞게 이어진다</li>
 *   <li>구간 시간은 그 구간을 지나는 열차들 소요 시간의 중앙값이다 (지연·조정된 몇 편에 끌려가지 않는다)</li>
 *   <li>급행처럼 역을 건너뛴 구간은 뺀다: 다른 열차가 A와 B 사이 다른 역에 섰다면 A→B는 이웃 역이 아니다</li>
 * </ol>
 * KRIC 시각표에는 열차 한두 편의 시각이 다른 역과 뒤바뀐 오류가 있다 (5호선 5056 열차의 고덕·영등포구청).
 * 그런 열차 하나가 있을 수 없는 구간(상일동→영등포구청 1분)을 만들거나 정상 구간을 건너뛴 구간으로 지우지 않도록,
 * 구간도 건너뛴 구간도 {@value #MIN_TRAINS}편 이상의 열차에서 나와야 인정한다.
 * 다만 하루 몇 편만 다니는 실제 구간(경의중앙선 문산→운천)도 있어, 열차가 적은 구간이라도 그 구간이 아니면 이어지지 않는
 * 역을 잇는다면 살린다. 잘못된 구간은 이미 다른 구간으로 이어진 역끼리를 잇는다.
 * 우리 역과 연결되지 않은 정차(수도권 밖, 원본 좌표 오류로 뺀 역)는 미리 지우고 넘긴다. 그러면 노선 중간의 빠진 역은
 * 앞뒤 역이 바로 이어지고(예: 발산→송정), 노선 끝의 빠진 역은 구간이 생기지 않는다.
 */
final class RideEdgeBuilder {

	/** 이 시각보다 이르면 다음 날로 본다 (막차는 00시를 넘어 다닌다: 23:58 → 00:02) */
	private static final int SERVICE_DAY_START = 3 * 3600;

	/** 한 열차의 연속 정차 사이가 이보다 길면 다른 운행으로 끊는다 (같은 번호를 하루에 다시 쓰는 경우) */
	private static final int MAX_GAP_SECONDS = 30 * 60;

	/**
	 * 건너뛴 구간을 찾을 때 한 열차에서 몇 정차 앞까지 볼지.
	 * 급행이 건너뛰는 역 수보다 크고, 순환선(2호선 43역)이 한 바퀴 돌아 같은 구간을 다시 만나지 않을 만큼 작아야 한다
	 */
	private static final int MAX_SKIP_SPAN = 15;

	/** 구간·건너뛴 구간을 인정하는 최소 열차 수 (시각이 잘못된 열차 한두 편을 걸러낸다) */
	static final int MIN_TRAINS = 3;

	private RideEdgeBuilder() {
	}

	/**
	 * @param stops 한 노선의 정차 (역은 이미 우리 역 ID로 바꾼 것)
	 * @return 출발역→도착역 구간(방향마다 따로)과, 열차가 너무 적어 뺀 구간
	 */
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

		// 열차가 적은 구간: 다른 구간으로 이어지지 않는 역을 잇는다면 실제로 드물게 다니는 구간이다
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

	/** 같은 열차 번호라도 시간이 크게 벌어지면 다른 운행이다 */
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
					// 같은 역이 연달아 나오면(운영기관 경계 등) 한 번만 센다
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
		// 한 운행에서 같은 건너뛴 구간은 한 번만 센다 (열차 수를 세기 위해)
		Set<Pair> skippedInRun = new HashSet<>();
		for (int i = 0; i + 1 < run.size(); i++) {
			Visit from = run.get(i);
			Visit next = run.get(i + 1);
			int duration = next.seconds() - from.seconds();
			if (duration > 0) {
				samples.computeIfAbsent(new Pair(from.stationId(), next.stationId()), pair -> new ArrayList<>())
					.add(duration);
			}
			// 이 열차가 from 다음에 사이 역을 거쳐 닿은 역들: from→그 역 구간은 다른 열차에서 나와도 건너뛴 구간이다.
			// 같은 역이 다시 나오면 멈춘다 (왕복 셔틀이나 순환이 같은 구간을 거꾸로 덮지 않게)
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

	/** HHMMSS → 운행일 기준 초 (03시 전은 다음 날로). 형식이 틀리면 null */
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

	/** 소요 시간(초)들의 중앙값을 분으로 (소수 둘째 자리) */
	private static BigDecimal median(List<Integer> durations) {
		List<Integer> sorted = durations.stream().sorted().toList();
		int size = sorted.size();
		double seconds = size % 2 == 1
			? sorted.get(size / 2)
			: (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
		return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
	}

	/**
	 * 만든 결과
	 *
	 * @param edges 구간
	 * @param rare  지난 열차가 {@value #MIN_TRAINS}편보다 적고 이미 이어진 역끼리를 이어서 뺀 구간
	 *              (시각표 오류일 가능성이 커 확인용으로 남긴다)
	 */
	record Result(List<RideEdge> edges, List<RideEdge> rare) {
	}

	/**
	 * 우리 역 ID로 바꾼 정차 하나
	 *
	 * @param arrival   도착 시각 HHMMSS (없을 수 있음)
	 * @param departure 출발 시각 HHMMSS (없을 수 있음). 있으면 출발 시각으로 잰다
	 */
	record TrainStop(String trainNo, long stationId, String arrival, String departure) {
	}

	/**
	 * 만든 구간
	 *
	 * @param minutes 소요 시간 (분, 중앙값)
	 * @param trains  이 구간을 지난 열차 수 (확인용)
	 */
	record RideEdge(long fromStationId, long toStationId, BigDecimal minutes, int trains) {
	}

	private record Visit(long stationId, int seconds) {
	}

	private record Pair(long from, long to) {
	}
}
