package com.hoesikday.backend.transit.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.hoesikday.backend.transit.loader.RideEdgeBuilder.Result;
import com.hoesikday.backend.transit.loader.RideEdgeBuilder.RideEdge;
import com.hoesikday.backend.transit.loader.RideEdgeBuilder.TrainStop;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 시각표로 열차 이동 구간을 만드는 규칙 */
class RideEdgeBuilderTest {

	private static final long A = 1;
	private static final long B = 2;
	private static final long C = 3;
	private static final long D = 4;
	private static final long E = 5;

	/** 열차 하나가 역마다 서는 시각 (stationIdAndTime: 역 ID, "HHMMSS"를 번갈아) */
	private static List<TrainStop> train(String trainNo, Object... stationIdAndTime) {
		List<TrainStop> stops = new ArrayList<>();
		for (int i = 0; i < stationIdAndTime.length; i += 2) {
			stops.add(new TrainStop(trainNo, (long) stationIdAndTime[i], null, (String) stationIdAndTime[i + 1]));
		}
		return stops;
	}

	/** 같은 시각표로 다니는 열차 여러 편 (구간은 열차 3편 이상에서 나와야 인정된다) */
	private static List<TrainStop> trains(int count, String trainNo, Object... stationIdAndTime) {
		List<TrainStop> stops = new ArrayList<>();
		for (int k = 1; k <= count; k++) {
			stops.addAll(train(trainNo + "-" + k, stationIdAndTime));
		}
		return stops;
	}

	@SafeVarargs
	private static Result result(List<TrainStop>... trains) {
		List<TrainStop> stops = new ArrayList<>();
		for (List<TrainStop> train : trains) {
			stops.addAll(train);
		}
		// 시각표는 역별로 오므로 열차 순서가 섞여 있다: 순서를 뒤집어 넘겨도 같은 결과여야 한다
		return RideEdgeBuilder.build(stops.reversed());
	}

	@SafeVarargs
	private static List<RideEdge> build(List<TrainStop>... trains) {
		return result(trains).edges();
	}

	private static RideEdge edge(List<RideEdge> edges, long from, long to) {
		return edges.stream()
			.filter(edge -> edge.fromStationId() == from && edge.toStationId() == to)
			.findFirst()
			.orElse(null);
	}

	@Test
	void 같은_열차의_연속한_두_정차가_구간이고_시간은_열차들의_중앙값이다() {
		List<RideEdge> edges = build(
			train("1", A, "080000", B, "080200", C, "080500"),
			train("2", A, "081000", B, "081230", C, "081530"),
			train("3", A, "082000", B, "082600", C, "082900"),
			// 반대 방향은 따로 만든다
			trains(3, "4", C, "090000", B, "090300", A, "090500"));

		assertThat(edges).hasSize(4);
		// A→B: 2분, 2.5분, 6분 → 중앙값 2.5분 (한 편이 늦어도 끌려가지 않는다)
		assertThat(edge(edges, A, B).minutes()).isEqualByComparingTo("2.5");
		assertThat(edge(edges, A, B).trains()).isEqualTo(3);
		assertThat(edge(edges, B, C).minutes()).isEqualByComparingTo("3");
		assertThat(edge(edges, C, B).minutes()).isEqualByComparingTo("3");
		assertThat(edge(edges, B, A).minutes()).isEqualByComparingTo("2");
		assertThat(edge(edges, A, C)).isNull();
	}

	@Test
	void 열차_수가_짝수면_가운데_두_값의_평균이다() {
		List<RideEdge> edges = build(
			trains(2, "1", A, "080000", B, "080100"),
			trains(2, "2", A, "081000", B, "081200"));

		assertThat(edge(edges, A, B).minutes()).isEqualByComparingTo("1.5");
	}

	@Test
	void 급행처럼_다른_열차가_사이_역에_선_구간은_뺀다() {
		List<RideEdge> edges = build(
			// 일반: A B C D
			trains(3, "C", A, "080000", B, "080200", C, "080400", D, "080600"),
			// 급행: A D (B, C 통과)
			trains(3, "E", A, "081000", D, "081430"));

		assertThat(edge(edges, A, D)).isNull();
		assertThat(edges).extracting(RideEdge::fromStationId, RideEdge::toStationId)
			.containsExactlyInAnyOrder(tuple(A, B), tuple(B, C), tuple(C, D));
	}

	@Test
	void 시각이_뒤바뀐_열차_한두_편은_구간을_만들지도_지우지도_못한다() {
		Result result = result(
			trains(5, "정상", A, "080000", B, "080200", C, "080400", D, "080600"),
			// B와 D의 시각이 뒤바뀐 열차: A D C B 순서가 된다
			train("오류", A, "090000", D, "090200", C, "090400", B, "090600"));

		// 오류 열차가 A와 B 사이에 D, C를 끼워 넣었어도 정상 구간 A→B는 지워지지 않는다
		assertThat(result.edges()).extracting(RideEdge::fromStationId, RideEdge::toStationId)
			.containsExactlyInAnyOrder(tuple(A, B), tuple(B, C), tuple(C, D));
		// 오류 열차만 지나는 있을 수 없는 구간은 확인용으로만 남는다 (A→D는 정상 열차가 사이 역에 서서 건너뛴 구간)
		assertThat(result.rare()).extracting(RideEdge::fromStationId, RideEdge::toStationId)
			.containsExactlyInAnyOrder(tuple(D, C), tuple(C, B));
	}

	@Test
	void 하루_몇_편만_다녀도_그_구간이_아니면_이어지지_않는_역이면_살린다() {
		Result result = result(
			trains(5, "본선", A, "080000", B, "080200", C, "080400"),
			// C에서 D로는 하루 2편만 간다 (경의중앙선 문산→운천)
			trains(2, "연장", B, "120000", C, "120200", D, "120800"));

		assertThat(edge(result.edges(), C, D)).isNotNull();
		assertThat(edge(result.edges(), C, D).trains()).isEqualTo(2);
		assertThat(result.rare()).isEmpty();
	}

	@Test
	void 지선은_열차_순서대로_갈라져_이어진다() {
		// 본선 A B C, 지선 B D (B에서 갈라짐)
		List<RideEdge> edges = build(
			trains(3, "1", A, "080000", B, "080200", C, "080400"),
			trains(3, "2", A, "081000", B, "081200", D, "081500"));

		assertThat(edge(edges, B, C)).isNotNull();
		assertThat(edge(edges, B, D)).isNotNull();
		assertThat(edge(edges, C, D)).isNull();
	}

	@Test
	void 순환선은_한_바퀴를_돌아도_이웃_구간이_빠지지_않는다() {
		// A B C D E A B C: 열차가 순환선을 계속 돈다
		List<RideEdge> edges = build(trains(3, "2001",
			A, "080000", B, "080200", C, "080400", D, "080600", E, "080800",
			A, "081000", B, "081200", C, "081400"));

		assertThat(edge(edges, A, B)).isNotNull();
		assertThat(edge(edges, E, A)).isNotNull();
		assertThat(edges).hasSize(5);
	}

	@Test
	void 자정을_넘는_열차도_시간을_이어서_잰다() {
		List<RideEdge> edges = build(trains(3, "1", A, "235800", B, "000100", C, "000300"));

		assertThat(edge(edges, A, B).minutes()).isEqualByComparingTo("3");
		assertThat(edge(edges, B, C).minutes()).isEqualByComparingTo("2");
	}

	@Test
	void 같은_열차_번호라도_30분_넘게_벌어지면_다른_운행이다() {
		// 아침에 A→B로 간 열차 번호를 저녁에 C→D에 다시 쓴다: B→C 구간이 생기면 안 된다
		Result result = result(trains(3, "1", A, "080000", B, "080200", C, "180000", D, "180200"));

		assertThat(edge(result.edges(), B, C)).isNull();
		assertThat(result.rare()).isEmpty();
		assertThat(result.edges()).hasSize(2);
	}

	@Test
	void 출발_시각이_없으면_도착_시각으로_재고_시각이_없는_정차는_뺀다() {
		List<TrainStop> stops = new ArrayList<>();
		for (int k = 1; k <= 3; k++) {
			stops.add(new TrainStop("1-" + k, A, null, "080000"));
			stops.add(new TrainStop("1-" + k, B, "080200", null));
			stops.add(new TrainStop("1-" + k, C, null, null));
		}

		List<RideEdge> edges = RideEdgeBuilder.build(stops).edges();

		assertThat(edges).singleElement().satisfies(edge -> {
			assertThat(edge.toStationId()).isEqualTo(B);
			assertThat(edge.minutes()).isEqualByComparingTo(BigDecimal.valueOf(2));
		});
	}

	@Test
	void 시각은_03시_전이면_다음_날로_본다() {
		assertThat(RideEdgeBuilder.serviceSeconds("053000")).isEqualTo(5 * 3600 + 30 * 60);
		assertThat(RideEdgeBuilder.serviceSeconds("001000")).isEqualTo(24 * 3600 + 10 * 60);
		assertThat(RideEdgeBuilder.serviceSeconds("0530")).isNull();
		assertThat(RideEdgeBuilder.serviceSeconds(null)).isNull();
	}
}
