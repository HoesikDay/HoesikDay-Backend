package com.hoesikday.backend.transit.check;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.transit.check.CheckPoint.Role;
import com.hoesikday.backend.transit.check.CheckRoute.Direction;
import com.hoesikday.backend.transit.check.TravelCheckReport.Baseline;
import com.hoesikday.backend.transit.check.TravelCheckReport.Method;
import com.hoesikday.backend.transit.check.TravelEstimator.Estimate;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class TravelCheckReportTest {

	private static final TravelCheckProperties PROPERTIES = new TravelCheckProperties("rooms.csv", "out", false,
		"seed", 67, 1.3, 3, 30, 7, 0.9, 3, 0.8, 0);

	private static final CheckPoint OFFICE = new CheckPoint(1, Role.OFFICE, "회사", 37.5, 127.0);

	/** 방 1 회사 → 가게, 그래프 추정 ours분, 카카오 kakao분 (express: 카카오가 급행을 탐) */
	private static RouteResult result(String venue, double ours, double kakao, boolean express) {
		CheckPoint to = new CheckPoint(1, Role.VENUE, venue, 37.5, 127.0);
		Estimate estimate = new Estimate("역1", "역2", 5, 5, 3, OptionalDouble.of(ours - 13),
			OptionalDouble.of(ours), OptionalDouble.of(ours - 10), 30, OptionalDouble.of(ours), 99);
		KakaoBreakdown breakdown = new KakaoBreakdown("SUBWAY", kakao, kakao - 12, 0, 12, 0, express, "");
		return new RouteResult(new CheckRoute(1, Direction.OFFICE_TO_VENUE, OFFICE, to, to), estimate,
			Optional.of(breakdown), Optional.of(breakdown), null);
	}

	@Test
	void 허용_오차_안인_비율과_넘은_경로_중_급행을_센다() {
		List<RouteResult> results = List.of(
			result("가", 30, 25, false),
			result("나", 40, 47, false),
			result("다", 51, 40, true),
			result("라", 20, 30, false));

		TravelCheckReport.Accuracy accuracy = TravelCheckReport.accuracy(results, Method.GRAPH, Baseline.FASTEST, 7);

		assertThat(accuracy.compared()).isEqualTo(4);
		// 오차 +5, -7(경계 포함), +11, -10
		assertThat(accuracy.within()).isEqualTo(2);
		assertThat(accuracy.misses()).isEqualTo(2);
		assertThat(accuracy.expressMisses()).isEqualTo(1);
		assertThat(accuracy.meanAbs()).isEqualTo(8.25);
		assertThat(accuracy.meanSigned()).isEqualTo(-0.25);
	}

	@Test
	void 카카오_차이가_작은_짝은_세지_않고_나머지_짝의_순서를_비교한다() {
		List<RouteResult> results = List.of(
			result("가", 20, 20, false),
			result("나", 30, 22, false),
			result("다", 25, 40, false));

		TravelCheckReport.OrderAgreement order = TravelCheckReport.order(results, Method.GRAPH, Baseline.FASTEST, 3);

		// 가-나: 카카오 차이 2분 → 제외. 가-다: 둘 다 가가 빠름 → 맞음. 나-다: 우리는 다가 빠름, 카카오는 나가 빠름 → 틀림
		assertThat(order.compared()).isEqualTo(2);
		assertThat(order.agreed()).isEqualTo(1);
	}

	@Test
	void 시간과_순서_기준을_모두_넘어야_합격이다() {
		assertThat(TravelCheckReport.passes(new TravelCheckReport.Accuracy(10, 9, 0, 0, 1, 0),
			new TravelCheckReport.OrderAgreement(10, 8), PROPERTIES)).isTrue();
		assertThat(TravelCheckReport.passes(new TravelCheckReport.Accuracy(10, 8, 0, 0, 2, 0),
			new TravelCheckReport.OrderAgreement(10, 10), PROPERTIES)).isFalse();
		assertThat(TravelCheckReport.passes(new TravelCheckReport.Accuracy(10, 10, 0, 0, 0, 0),
			new TravelCheckReport.OrderAgreement(10, 7), PROPERTIES)).isFalse();
		assertThat(TravelCheckReport.passes(new TravelCheckReport.Accuracy(0, 0, 0, 0, 0, 0),
			new TravelCheckReport.OrderAgreement(0, 0), PROPERTIES)).isFalse();
	}

	@Test
	void 방마다_회사에서_가게_가게에서_집_경로를_만든다() {
		List<CheckPoint> points = List.of(
			OFFICE,
			new CheckPoint(1, Role.VENUE, "가", 37.51, 127.01),
			new CheckPoint(1, Role.VENUE, "나", 37.52, 127.02),
			new CheckPoint(1, Role.HOME, "집", 37.6, 127.1));

		List<CheckRoute> routes = CheckRoute.of(points);

		assertThat(routes).extracting(route -> route.direction() + ":" + route.from().name() + ">" + route.to().name())
			.containsExactly("OFFICE_TO_VENUE:회사>가", "OFFICE_TO_VENUE:회사>나", "VENUE_TO_HOME:가>집",
				"VENUE_TO_HOME:나>집");
	}
}
