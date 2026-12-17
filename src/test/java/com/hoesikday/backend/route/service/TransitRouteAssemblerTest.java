package com.hoesikday.backend.route.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Fare;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Path;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Route;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.RouteProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Stop;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.dto.RouteFareResponse;
import com.hoesikday.backend.route.dto.RouteLegKind;
import com.hoesikday.backend.route.dto.RouteLegResponse;
import com.hoesikday.backend.route.dto.RouteResponse;
import com.hoesikday.backend.route.dto.RouteType;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 카카오 응답 → 가는 길 경로 변환. 값은 실제 응답(2026-12-17)에서 가져왔다:
 * 테헤란로 건물(37.5001, 127.0365) → 여의도 IFC(37.5253, 126.9255), 강남역 → 여의도역.
 */
class TransitRouteAssemblerTest {

	private static final LatLng OFFICE = new LatLng(37.500100, 127.036500);
	private static final LatLng IFC = new LatLng(37.525300, 126.925500);

	/** 실제 응답: 언주 → 여의도 9호선만. 총 3029초인데 step은 1430초 → 1599초가 출발·도착 도보 */
	private static final Route UNJU_LINE9 = route("SUBWAY", 3029, 12446, 0, new Fare(1650, null, null),
		subway("9호선", "일반", 1430, 10900, List.of("언주", "신논현", "사평", "고속터미널", "신반포", "구반포", "동작(현충원)",
			"흑석(중앙대입구)", "노들", "노량진", "샛강", "여의도"), point(127.03397085, 37.50733551),
			point(126.92466104, 37.52117015)));

	/** 실제 응답: 3412 버스 → 걸어서 환승 → 9호선 급행. 총 2464초, step 합 1523초 */
	private static final Route BUS_THEN_EXPRESS = route("BUS_AND_SUBWAY", 2464, 12561, 1, new Fare(1650, null, null),
		bus(List.of(new Vehicle("3412", "지선")), 356, 1207, List.of("역삼역4번출구", "강남역12번출구", "강남역11번출구",
			"신논현역6번출구"), point(127.0349599, 37.50040001), point(127.02579091, 37.50238486)),
		walking(367, 331, point(127.02579197, 37.50238543), point(127.02548073, 37.50480751)),
		subway("9호선", "급행", 800, 10100, List.of("신논현", "고속터미널", "동작(현충원)", "노량진", "여의도"),
			point(127.02549204, 37.50481117), point(126.92466104, 37.52117015)));

	@Test
	void 출발지에서_첫_역까지와_마지막_역에서_도착지까지_걷는_구간을_직선거리_비율로_채운다() {
		RouteResponse route = only(TransitRouteAssembler.assemble(List.of(UNJU_LINE9), OFFICE, IFC));

		// 총 3029초 = 50.5분 → 50분 (반올림)
		assertThat(route.minutes()).isEqualTo(50);
		assertThat(route.legs()).extracting(RouteLegResponse::kind)
			.containsExactly(RouteLegKind.WALK, RouteLegKind.SUBWAY, RouteLegKind.WALK);
		RouteLegResponse toStation = route.legs().get(0);
		RouteLegResponse subway = route.legs().get(1);
		RouteLegResponse fromStation = route.legs().get(2);
		// 회사 → 언주역 입구 약 835m, 여의도역 → IFC 약 465m: 1599초를 이 비율로 나눈다 (1027초 / 572초)
		assertThat(toStation.distanceMeters()).isCloseTo(835, within(10));
		assertThat(fromStation.distanceMeters()).isCloseTo(465, within(10));
		assertThat(toStation.minutes()).isEqualTo(17);
		assertThat(subway.minutes()).isEqualTo(24);
		assertThat(fromStation.minutes()).isEqualTo(9);
		// 막대 그래프가 총 시간과 맞게 구간 합 = 총 시간
		assertThat(sumOfLegs(route)).isEqualTo(route.minutes());
		assertThat(toStation.lineName()).isNull();
		assertThat(toStation.boardStop()).isNull();
	}

	@Test
	void 타는_구간에는_노선과_타고_내리는_역과_정거장_수가_들어간다() {
		RouteResponse route = only(TransitRouteAssembler.assemble(List.of(UNJU_LINE9), OFFICE, IFC));

		RouteLegResponse subway = route.legs().get(1);
		assertThat(subway.lineName()).isEqualTo("9호선");
		assertThat(subway.lineType()).isEqualTo("일반");
		assertThat(subway.boardStop()).isEqualTo("언주");
		assertThat(subway.alightStop()).isEqualTo("여의도");
		assertThat(subway.stopCount()).isEqualTo(11);
		assertThat(subway.otherLineCount()).isZero();
		assertThat(subway.distanceMeters()).isEqualTo(10900);
		assertThat(route.type()).isEqualTo(RouteType.SUBWAY);
		assertThat(route.distanceMeters()).isEqualTo(12446);
		assertThat(route.transfers()).isZero();
		assertThat(route.fare()).isEqualTo(new RouteFareResponse(1650, 1650));
	}

	@Test
	void 역_좌표에서_출발해_총_시간과_구간_합이_같으면_걷는_구간을_더하지_않는다() {
		// 실제 응답: 강남역 → 여의도역 9호선 급행만. 총 800초 = step 800초
		Route stationToStation = route("SUBWAY", 800, 10100, 0, new Fare(1650, null, null),
			subway("9호선", "급행", 800, 10100, List.of("신논현", "고속터미널", "동작(현충원)", "노량진", "여의도"),
				point(127.02549204, 37.50481117), point(126.92466104, 37.52117015)));

		RouteResponse route = only(TransitRouteAssembler.assemble(List.of(stationToStation),
			new LatLng(37.497942, 127.027621), new LatLng(37.521624, 126.924191)));

		assertThat(route.legs()).extracting(RouteLegResponse::kind).containsExactly(RouteLegKind.SUBWAY);
		assertThat(route.minutes()).isEqualTo(13);
	}

	@Test
	void 경로는_총_시간이_짧은_순이고_같으면_환승이_적은_순이다() {
		// 카카오는 63분 버스를 맨 앞에 줬다
		Route slowBus = route("BUS", 3811, 13000, 0, new Fare(1500, null, null),
			bus(List.of(new Vehicle("360", "간선")), 3391, 13000, List.of("역삼역4번출구", "여의도환승센터"),
				point(127.0349599, 37.50040001), point(126.9255, 37.5253)));
		Route sameTimeMoreTransfers = route("BUS_AND_SUBWAY", 3029, 12000, 2, new Fare(1650, null, null),
			subway("2호선", "일반", 3029, 12000, List.of("역삼", "여의도"), point(127.0365, 37.5001),
				point(126.9255, 37.5253)));

		List<RouteResponse> routes = TransitRouteAssembler.assemble(
			List.of(slowBus, sameTimeMoreTransfers, UNJU_LINE9, BUS_THEN_EXPRESS), OFFICE, IFC);

		assertThat(routes).extracting(RouteResponse::minutes).containsExactly(41, 50, 50, 64);
		assertThat(routes).extracting(RouteResponse::type).containsExactly(RouteType.BUS_AND_SUBWAY,
			RouteType.SUBWAY, RouteType.BUS_AND_SUBWAY, RouteType.BUS);
		// 50분 둘 중 환승 0회가 먼저
		assertThat(routes.get(1).transfers()).isZero();
		assertThat(routes.get(2).transfers()).isEqualTo(2);
	}

	@Test
	void 버스_환승_경로도_구간_합이_총_시간과_같다() {
		RouteResponse route = only(TransitRouteAssembler.assemble(List.of(BUS_THEN_EXPRESS), OFFICE, IFC));

		assertThat(route.legs()).extracting(RouteLegResponse::kind).containsExactly(RouteLegKind.WALK,
			RouteLegKind.BUS, RouteLegKind.WALK, RouteLegKind.SUBWAY, RouteLegKind.WALK);
		assertThat(route.minutes()).isEqualTo(41);
		assertThat(sumOfLegs(route)).isEqualTo(41);
		RouteLegResponse bus = route.legs().get(1);
		assertThat(bus.lineName()).isEqualTo("3412");
		assertThat(bus.lineType()).isEqualTo("지선");
		assertThat(bus.boardStop()).isEqualTo("역삼역4번출구");
		assertThat(bus.alightStop()).isEqualTo("신논현역6번출구");
		assertThat(bus.stopCount()).isEqualTo(3);
		// 환승 때 걷는 구간은 카카오 값 그대로
		assertThat(route.legs().get(2).distanceMeters()).isEqualTo(331);
		assertThat(route.legs().get(3).lineType()).isEqualTo("급행");
	}

	@Test
	void 요금이_갈리면_범위로_주고_같은_구간_다른_버스는_수로_준다() {
		// 실제 응답: 643 외 6대 (요금 1650~3200원)
		Route manyBuses = route("BUS_AND_SUBWAY", 1765, 11321, 1, new Fare(null, 1650, 3200),
			bus(List.of(new Vehicle("643", "간선"), new Vehicle("1570", "직행"), new Vehicle("1550", "직행")), 1765,
				11321, List.of("강남역", "여의도"), point(127.0276, 37.4979), point(126.9242, 37.5216)));

		RouteResponse route = only(TransitRouteAssembler.assemble(List.of(manyBuses),
			new LatLng(37.4979, 127.0276), new LatLng(37.5216, 126.9242)));

		assertThat(route.fare()).isEqualTo(new RouteFareResponse(1650, 3200));
		assertThat(route.legs().getFirst().lineName()).isEqualTo("643");
		assertThat(route.legs().getFirst().otherLineCount()).isEqualTo(2);
	}

	@Test
	void 요금이_없으면_null이다() {
		Route noFare = route("SUBWAY", 800, 10100, 0, null,
			subway("9호선", "급행", 800, 10100, List.of("신논현", "여의도"), point(127.0255, 37.5048),
				point(126.9247, 37.5212)));

		assertThat(only(TransitRouteAssembler.assemble(List.of(noFare), new LatLng(37.5048, 127.0255),
			new LatLng(37.5212, 126.9247))).fare()).isNull();
	}

	@Test
	void 첫_구간이_걷기면_출발_도보를_그_구간에_더한다() {
		Route walkFirst = route("SUBWAY", 1200, 5000, 0, new Fare(1400, null, null),
			walking(120, 100, point(127.0365, 37.5010), point(127.0364, 37.5006)),
			subway("2호선", "일반", 900, 4900, List.of("역삼", "강남", "교대"), point(127.0364, 37.5006),
				point(127.0140, 37.4934)));

		RouteResponse route = only(TransitRouteAssembler.assemble(List.of(walkFirst),
			new LatLng(37.5030, 127.0365), new LatLng(37.4934, 127.0140)));

		// 도착점은 마지막 정거장과 같은 좌표라 180초가 모두 출발 쪽으로 간다 → 걷기 하나로 합친다
		assertThat(route.legs()).extracting(RouteLegResponse::kind)
			.containsExactly(RouteLegKind.WALK, RouteLegKind.SUBWAY);
		assertThat(route.legs().getFirst().minutes()).isEqualTo(5);
		assertThat(route.minutes()).isEqualTo(20);
	}

	@Test
	void 모르는_경로나_구간_종류가_있는_경로는_뺀다() {
		Route unknownRoute = route("FERRY", 600, 1000, 0, null,
			subway("한강버스", "일반", 600, 1000, List.of("여의도", "잠실"), point(126.93, 37.52), point(127.08, 37.52)));
		Route unknownStep = route("SUBWAY", 600, 1000, 0, null,
			new Step(new StepProperties("TRAIN", 1000, 600, null, List.of(), List.of()), null));

		assertThat(TransitRouteAssembler.assemble(List.of(unknownRoute, unknownStep, UNJU_LINE9), OFFICE, IFC))
			.extracting(RouteResponse::minutes).containsExactly(50);
	}

	private static RouteResponse only(List<RouteResponse> routes) {
		assertThat(routes).hasSize(1);
		return routes.getFirst();
	}

	private static int sumOfLegs(RouteResponse route) {
		return route.legs().stream().mapToInt(RouteLegResponse::minutes).sum();
	}

	private static Route route(String type, int totalSeconds, int distance, int transfers, Fare fare, Step... steps) {
		return new Route(new RouteProperties(type, distance, totalSeconds, transfers, fare), Arrays.asList(steps));
	}

	private static Step subway(String line, String lineType, int seconds, int distance, List<String> stops,
		List<Double> first, List<Double> last) {
		return new Step(new StepProperties("SUBWAY", distance, seconds, null, stops(stops),
			List.of(new Vehicle(line, lineType))), new Path(List.of(first, last)));
	}

	private static Step bus(List<Vehicle> vehicles, int seconds, int distance, List<String> stops,
		List<Double> first, List<Double> last) {
		return new Step(new StepProperties("BUS", distance, seconds, null, stops(stops), vehicles),
			new Path(List.of(first, last)));
	}

	private static Step walking(int seconds, int distance, List<Double> first, List<Double> last) {
		return new Step(new StepProperties("WALKING", distance, seconds, null, List.of(), null),
			new Path(List.of(first, last)));
	}

	private static List<Stop> stops(List<String> names) {
		return names.stream().map(Stop::new).toList();
	}

	/** 카카오 path 점은 [경도, 위도] */
	private static List<Double> point(double longitude, double latitude) {
		return List.of(longitude, latitude);
	}
}
