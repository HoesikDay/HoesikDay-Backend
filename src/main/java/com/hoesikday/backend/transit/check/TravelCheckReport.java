package com.hoesikday.backend.transit.check;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * 우리 추정과 카카오를 비교해 합격 여부를 낸다. 판정은 가장 빠른 카카오 경로(버스 포함, 사람이 실제로 고를 경로) 기준이고,
 * 지하철만 타는 카카오 경로와의 비교는 원인을 나눠 보는 참고값이다.
 * <ul>
 *   <li>시간: |우리 - 카카오| ≤ 허용 오차인 경로의 비율</li>
 *   <li>순서: 같은 방·같은 방향(회사 → 가게들, 가게들 → 집)의 후보 두 개씩 짝지어, 어느 쪽이 빠른지가 카카오와 같은 비율.
 *       카카오 기준 차이가 작은 짝은 "비슷함"이라 세지 않는다. 우리 값이 같으면 틀린 것으로 센다</li>
 * </ul>
 */
final class TravelCheckReport {

	enum Method {
		/** 그래프 + 걷기 + 대기 고정 (가) */
		GRAPH,
		/** 시각표 + 걷기 (가′) */
		TIMETABLE
	}

	enum Baseline {
		/** 카카오 경로 중 가장 빠른 것 (버스 포함) */
		FASTEST,
		/** 지하철만 타는 카카오 경로 중 가장 빠른 것 */
		SUBWAY_ONLY
	}

	private TravelCheckReport() {
	}

	/**
	 * @param compared      비교한 경로 수 (우리·카카오 값이 모두 있는 경로)
	 * @param within        허용 오차 안인 경로 수
	 * @param meanAbs       평균 절대 오차 (분)
	 * @param meanSigned    평균 오차 (분, 양수면 우리가 길게 추정)
	 * @param misses        허용 오차를 넘은 경로 수
	 * @param expressMisses 넘은 경로 중 카카오가 급행을 탄 경로 수
	 */
	record Accuracy(int compared, int within, double meanAbs, double meanSigned, int misses, int expressMisses) {

		double ratio() {
			return compared == 0 ? 0 : (double) within / compared;
		}
	}

	/** @param compared 센 짝 수 (비슷한 짝 제외), @param agreed 순서가 같은 짝 수 */
	record OrderAgreement(int compared, int agreed) {

		double ratio() {
			return compared == 0 ? 0 : (double) agreed / compared;
		}
	}

	static Accuracy accuracy(List<RouteResult> results, Method method, Baseline baseline, double tolerance) {
		int compared = 0;
		int within = 0;
		int expressMisses = 0;
		double absSum = 0;
		double signedSum = 0;
		for (RouteResult result : results) {
			OptionalDouble error = result.error(method, baseline);
			if (error.isEmpty()) {
				continue;
			}
			double value = error.getAsDouble();
			compared++;
			absSum += Math.abs(value);
			signedSum += value;
			if (Math.abs(value) <= tolerance) {
				within++;
			} else if (result.kakao(baseline).map(KakaoBreakdown::express).orElse(false)) {
				expressMisses++;
			}
		}
		return new Accuracy(compared, within, compared == 0 ? 0 : absSum / compared,
			compared == 0 ? 0 : signedSum / compared, compared - within, expressMisses);
	}

	static OrderAgreement order(List<RouteResult> results, Method method, Baseline baseline, double tieMinutes) {
		Map<String, List<RouteResult>> groups = new LinkedHashMap<>();
		results.forEach(result -> groups.computeIfAbsent(
			result.route().room() + "|" + result.route().direction(), key -> new ArrayList<>()).add(result));

		int compared = 0;
		int agreed = 0;
		for (List<RouteResult> group : groups.values()) {
			for (int i = 0; i < group.size(); i++) {
				for (int j = i + 1; j < group.size(); j++) {
					RouteResult a = group.get(i);
					RouteResult b = group.get(j);
					OptionalDouble oursA = a.ours(method);
					OptionalDouble oursB = b.ours(method);
					Optional<KakaoBreakdown> kakaoA = a.kakao(baseline);
					Optional<KakaoBreakdown> kakaoB = b.kakao(baseline);
					if (oursA.isEmpty() || oursB.isEmpty() || kakaoA.isEmpty() || kakaoB.isEmpty()) {
						continue;
					}
					double kakaoDiff = kakaoA.get().total() - kakaoB.get().total();
					if (Math.abs(kakaoDiff) <= tieMinutes) {
						continue;
					}
					compared++;
					double oursDiff = oursA.getAsDouble() - oursB.getAsDouble();
					if (Math.signum(oursDiff) == Math.signum(kakaoDiff)) {
						agreed++;
					}
				}
			}
		}
		return new OrderAgreement(compared, agreed);
	}

	static boolean passes(Accuracy accuracy, OrderAgreement order, TravelCheckProperties properties) {
		return accuracy.compared() > 0 && order.compared() > 0
			&& accuracy.ratio() >= properties.passRatio()
			&& order.ratio() >= properties.orderPassRatio();
	}

	/** 사람이 읽는 요약 */
	static String summary(List<RouteResult> results, TravelCheckProperties properties) {
		StringBuilder out = new StringBuilder();
		long kakaoFailed = results.stream().filter(result -> result.kakaoError() != null).count();
		long kakaoNoRoute = results.stream()
			.filter(result -> result.kakaoError() == null && result.kakaoFastest().isEmpty())
			.count();
		long withoutSubwayOnly = results.stream()
			.filter(result -> result.kakaoFastest().isPresent() && result.kakaoSubway().isEmpty())
			.count();
		line(out, "경로 %d개 (카카오 실패 %d, 카카오 경로 없음 %d, 지하철만 타는 카카오 경로 없음 %d)",
			results.size(), kakaoFailed, kakaoNoRoute, withoutSubwayOnly);
		line(out, "기준: |우리 - 카카오| ≤ %.0f분인 경로 %.0f%% 이상, 후보 순서 일치 %.0f%% 이상 (카카오 차이 %.0f분 이하 짝 제외)",
			properties.toleranceMinutes(), properties.passRatio() * 100, properties.orderPassRatio() * 100,
			properties.orderTieMinutes());
		line(out, "추정 값: 걷기 직선 × %.2f ÷ %.0fm/분, 그래프 대기 %.1f분, 시각표 평균 %d분 창",
			properties.walkDetour(), properties.walkMetersPerMinute(), properties.waitMinutes(),
			properties.windowMinutes());
		out.append('\n');

		for (Baseline baseline : Baseline.values()) {
			line(out, "[카카오 %s 기준]%s", baseline == Baseline.FASTEST ? "가장 빠른 경로(버스 포함)" : "지하철만 타는 경로",
				baseline == Baseline.FASTEST ? " ← 판정" : " (참고)");
			for (Method method : Method.values()) {
				Accuracy accuracy = accuracy(results, method, baseline, properties.toleranceMinutes());
				OrderAgreement order = order(results, method, baseline, properties.orderTieMinutes());
				line(out, "  %s: ±%.0f분 안 %d/%d (%.0f%%), 평균 절대 오차 %.1f분, 평균 오차 %+.1f분, 순서 %d/%d (%.0f%%)%s",
					label(method), properties.toleranceMinutes(), accuracy.within(), accuracy.compared(),
					accuracy.ratio() * 100, accuracy.meanAbs(), accuracy.meanSigned(), order.agreed(),
					order.compared(), order.ratio() * 100,
					baseline == Baseline.FASTEST ? (passes(accuracy, order, properties) ? " → 합격" : " → 불합격") : "");
				line(out, "      넘은 경로 %d개 중 카카오가 급행을 탄 경로 %d개", accuracy.misses(), accuracy.expressMisses());
			}
		}
		out.append('\n');
		breakdown(out, results);
		out.append('\n');
		worst(out, results, properties);
		return out.toString();
	}

	/** 구간별 평균 (지하철만 타는 카카오 경로와 비교): 어느 쪽에서 차이가 나는지 */
	private static void breakdown(StringBuilder out, List<RouteResult> results) {
		double count = 0;
		double oursWalk = 0;
		double oursWait = 0;
		double oursGraphRide = 0;
		double oursTimetableRide = 0;
		double kakaoRest = 0;
		double kakaoRide = 0;
		for (RouteResult result : results) {
			TravelEstimator.Estimate estimate = result.estimate();
			Optional<KakaoBreakdown> kakao = result.kakaoSubway();
			if (kakao.isEmpty() || estimate.graphRide().isEmpty() || estimate.timetableRide().isEmpty()) {
				continue;
			}
			count++;
			oursWalk += estimate.walkFrom() + estimate.walkTo();
			oursWait += estimate.waitMinutes();
			oursGraphRide += estimate.graphRide().getAsDouble();
			oursTimetableRide += estimate.timetableRide().getAsDouble();
			kakaoRest += kakao.get().rest();
			kakaoRide += kakao.get().ride() + kakao.get().transferWalk();
		}
		if (count == 0) {
			line(out, "[구간별] 비교할 경로 없음");
			return;
		}
		line(out, "[구간별 평균, 지하철만 타는 카카오 경로 %d개]", (int) count);
		line(out, "  역까지 걷기(양쪽): 우리 %.1f분 / 카카오 나머지(걷기+대기 추정) %.1f분", oursWalk / count, kakaoRest / count);
		line(out, "  지하철(환승 포함): 그래프 %.1f분 (+대기 %.1f분) / 시각표 %.1f분 (대기 포함) / 카카오 탄 시간+환승 걷기 %.1f분",
			oursGraphRide / count, oursWait / count, oursTimetableRide / count, kakaoRide / count);
		line(out, "  (카카오 응답에는 역까지 걷기 구간이 따로 없어 전체에서 뺀 값이다. 대기가 어느 쪽에 들어가는지는 알 수 없다)");
	}

	private static void worst(StringBuilder out, List<RouteResult> results, TravelCheckProperties properties) {
		line(out, "[가장 크게 틀린 경로, 그래프 기준 · 카카오 가장 빠른 경로]");
		results.stream()
			.filter(result -> result.error(Method.GRAPH, Baseline.FASTEST).isPresent())
			.sorted(Comparator.comparingDouble(
				(RouteResult result) -> -Math.abs(result.error(Method.GRAPH, Baseline.FASTEST).getAsDouble())))
			.limit(8)
			.forEach(result -> {
				KakaoBreakdown kakao = result.kakaoFastest().orElseThrow();
				line(out, "  방%d %s → %s: 그래프 %.0f, 시각표 %s, 카카오 %.0f (%s, %s)", result.route().room(),
					result.route().from().name(), result.route().to().name(),
					result.estimate().graphTotal().getAsDouble(), format(result.estimate().timetableTotal()),
					kakao.total(), kakao.type(), kakao.lines());
			});
	}

	private static String label(Method method) {
		return method == Method.GRAPH ? "그래프(가)" : "시각표(가′)";
	}

	private static String format(OptionalDouble value) {
		return value.isPresent() ? String.format(Locale.ROOT, "%.0f", value.getAsDouble()) : "-";
	}

	private static void line(StringBuilder out, String format, Object... args) {
		out.append(String.format(Locale.ROOT, format, args)).append('\n');
	}
}
