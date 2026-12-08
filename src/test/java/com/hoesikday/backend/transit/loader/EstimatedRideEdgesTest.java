package com.hoesikday.backend.transit.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.hoesikday.backend.transit.loader.EstimatedRideEdges.Coordinate;
import com.hoesikday.backend.transit.loader.RideEdgeBuilder.RideEdge;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 시각표가 없는 2호선 지선 구간을 좌표 거리로 추정하는 규칙 */
class EstimatedRideEdgesTest {

	/** 2호선 지선 10개 역 + 본선 2개 역 (실제 좌표) */
	private static final Map<String, Coordinate> COORDINATES = Map.ofEntries(
		Map.entry("성수", new Coordinate(37.5446280, 127.0559830)),
		Map.entry("용답", new Coordinate(37.5620660, 127.0508786)),
		Map.entry("신답", new Coordinate(37.5698470, 127.0470480)),
		Map.entry("용두", new Coordinate(37.5740120, 127.0381100)),
		Map.entry("신설동", new Coordinate(37.5746530, 127.0251580)),
		Map.entry("신도림", new Coordinate(37.5088150, 126.8912220)),
		Map.entry("도림천", new Coordinate(37.5145589, 126.8825860)),
		Map.entry("양천구청", new Coordinate(37.5123294, 126.8655930)),
		Map.entry("신정네거리", new Coordinate(37.5202180, 126.8528490)),
		Map.entry("까치산", new Coordinate(37.5322000, 126.8464500)),
		Map.entry("뚝섬", new Coordinate(37.5474020, 127.0473700)),
		Map.entry("한양대", new Coordinate(37.5556850, 127.0436480)));

	private final Map<String, Long> stationIds = new HashMap<>();
	private final Map<Long, Coordinate> coordinates = new HashMap<>();

	EstimatedRideEdgesTest() {
		long id = 1;
		for (Map.Entry<String, Coordinate> entry : COORDINATES.entrySet()) {
			stationIds.put(entry.getKey(), id);
			coordinates.put(id, entry.getValue());
			id++;
		}
	}

	private long id(String name) {
		return stationIds.get(name);
	}

	/** 뚝섬↔한양대 시각표 구간: 평균 속도를 정한다 */
	private List<RideEdge> mainLine(BigDecimal minutes) {
		return List.of(
			new RideEdge(id("뚝섬"), id("한양대"), minutes, 100),
			new RideEdge(id("한양대"), id("뚝섬"), minutes, 100));
	}

	@Test
	void 지선_구간을_양방향으로_만들고_시간은_본선_평균_속도로_잰_거리다() {
		double mainMeters = EstimatedRideEdges.distance(COORDINATES.get("뚝섬"), COORDINATES.get("한양대"));
		List<RideEdge> estimated = EstimatedRideEdges.estimate("2호선", mainLine(new BigDecimal("2.00")), stationIds,
			coordinates);

		// 성수~신설동 4구간 + 신도림~까치산 4구간, 양방향
		assertThat(estimated).hasSize(16);
		assertThat(estimated).allSatisfy(edge -> assertThat(edge.trains()).isZero());
		RideEdge seongsuToYongdap = estimated.stream()
			.filter(edge -> edge.fromStationId() == id("성수") && edge.toStationId() == id("용답"))
			.findFirst().orElseThrow();
		double expected = EstimatedRideEdges.distance(COORDINATES.get("성수"), COORDINATES.get("용답"))
			/ (mainMeters / 2.0);
		assertThat(seongsuToYongdap.minutes().doubleValue()).isCloseTo(expected, within(0.01));
		assertThat(estimated).anySatisfy(edge -> {
			assertThat(edge.fromStationId()).isEqualTo(id("까치산"));
			assertThat(edge.toStationId()).isEqualTo(id("신정네거리"));
		});
	}

	@Test
	void 시각표로_만든_구간이_있으면_추정하지_않는다() {
		List<RideEdge> timetable = new ArrayList<>(mainLine(new BigDecimal("2.00")));
		timetable.add(new RideEdge(id("성수"), id("용답"), new BigDecimal("2.50"), 50));

		List<RideEdge> estimated = EstimatedRideEdges.estimate("2호선", timetable, stationIds, coordinates);

		assertThat(estimated).hasSize(15);
		assertThat(estimated).noneSatisfy(edge -> {
			assertThat(edge.fromStationId()).isEqualTo(id("성수"));
			assertThat(edge.toStationId()).isEqualTo(id("용답"));
		});
	}

	@Test
	void 표에_없는_호선은_추정하지_않는다() {
		assertThat(EstimatedRideEdges.estimate("3호선", List.of(), stationIds, coordinates)).isEmpty();
	}

	@Test
	void 추정할_역이_역_데이터에_없으면_멈춘다() {
		stationIds.remove("용두");

		assertThatThrownBy(() -> EstimatedRideEdges.estimate("2호선", mainLine(new BigDecimal("2.00")), stationIds,
			coordinates))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("2호선 용두");
	}

	@Test
	void 직선거리는_하버사인으로_잰다() {
		// 위도 0.01도 ≈ 1,112m
		double meters = EstimatedRideEdges.distance(new Coordinate(37.50, 127.0), new Coordinate(37.51, 127.0));
		assertThat(meters).isCloseTo(1112, within(2.0));
	}
}
