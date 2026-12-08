package com.hoesikday.backend.transit.loader;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.transit.loader.RideEdgeBuilder.TrainStop;
import com.hoesikday.backend.transit.loader.TrainConnectionBuilder.Connection;
import com.hoesikday.backend.transit.loader.TrainConnectionBuilder.Result;
import com.hoesikday.backend.transit.loader.TrainConnectionBuilder.StationPair;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TrainConnectionBuilderTest {

	private static final long A = 1;
	private static final long B = 2;
	private static final long C = 3;
	private static final long D = 4;

	@Test
	void 같은_열차의_정차를_시각순으로_이어_출발_시각에서_다음_역_도착_시각까지_연결한다() {
		List<TrainStop> stops = new ArrayList<>();
		// 정차 순서가 섞여 와도 시각순으로 잇는다. 자정을 넘긴 정차는 다음 날이다
		stops.add(stop("1001", C, "000200", null));
		stops.add(stop("1001", A, null, "235500"));
		stops.add(stop("1001", B, "235800", "235830"));
		for (String train : List.of("1002", "1003")) {
			stops.add(stop(train, A, null, "120000"));
			stops.add(stop(train, B, "120300", "120330"));
		}

		Result result = TrainConnectionBuilder.build(stops, Set.of(new StationPair(B, C)), 10);

		assertThat(result.connections()).contains(
			new Connection(10, A, 86_100, B, 86_280),
			new Connection(10, B, 86_310, C, 86_520));
		// 운행마다 번호를 매기고, 다음 노선은 이어서 매긴다
		assertThat(result.connections()).extracting(Connection::trip).containsOnly(10, 11, 12);
		assertThat(result.nextTrip()).isEqualTo(13);
	}

	@Test
	void 급행처럼_역을_건너뛴_연결도_남긴다() {
		List<TrainStop> stops = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			String train = "E10" + i;
			stops.add(stop(train, A, null, "0800" + i + "0"));
			stops.add(stop(train, C, "0805" + i + "0", null));
		}

		Result result = TrainConnectionBuilder.build(stops, Set.of(), 0);

		assertThat(result.connections()).extracting(Connection::pair).containsOnly(new StationPair(A, C));
		assertThat(result.connections()).hasSize(3);
	}

	@Test
	void 열차가_적고_구간으로_인정되지_않은_연결은_시각표_오류로_보고_뺀다() {
		List<TrainStop> stops = new ArrayList<>();
		// 정상 열차 3편: A → B → C
		for (String train : List.of("5001", "5002", "5003")) {
			stops.add(stop(train, A, null, "100000"));
			stops.add(stop(train, B, "100200", "100230"));
			stops.add(stop(train, C, "100400", null));
		}
		// 5056: C 시각이 다른 역(D)과 뒤바뀌어 A → D → B → C 순서가 된다
		stops.add(stop("5056", A, null, "110000"));
		stops.add(stop("5056", B, "110200", "110230"));
		stops.add(stop("5056", D, "110100", "110110"));
		// 하루 한 편만 다니는 실제 구간 (구간 적재가 살린 구간)
		stops.add(stop("9001", C, null, "120000"));
		stops.add(stop("9001", D, "120500", null));

		Result result = TrainConnectionBuilder.build(stops, Set.of(new StationPair(C, D)), 0);

		assertThat(result.dropped()).extracting(Connection::pair)
			.containsExactlyInAnyOrder(new StationPair(A, D), new StationPair(D, B));
		assertThat(result.connections()).extracting(Connection::pair).contains(new StationPair(C, D));
	}

	@Test
	void 시간이_30분_넘게_벌어진_같은_번호는_다른_운행이다() {
		List<TrainStop> stops = List.of(
			stop("2001", A, null, "060000"),
			stop("2001", B, "060200", null),
			stop("2001", B, null, "090000"),
			stop("2001", A, "090200", null));

		Result result = TrainConnectionBuilder.build(stops, Set.of(new StationPair(A, B), new StationPair(B, A)), 0);

		assertThat(result.connections()).containsExactly(
			new Connection(0, A, 21_600, B, 21_720),
			new Connection(1, B, 32_400, A, 32_520));
	}

	private static TrainStop stop(String trainNo, long stationId, String arrival, String departure) {
		return new TrainStop(trainNo, stationId, arrival, departure);
	}
}
