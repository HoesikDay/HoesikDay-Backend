package com.hoesikday.backend.transit.check;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Route;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.RouteProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import java.util.List;
import org.junit.jupiter.api.Test;

class KakaoBreakdownTest {

	private static Step step(String type, int seconds, Vehicle... vehicles) {
		return new Step(new StepProperties(type, null, seconds, null, List.of(), List.of(vehicles)), null);
	}

	private static Route route(String type, int totalSeconds, Step... steps) {
		return new Route(new RouteProperties(type, null, totalSeconds, 1, null), List.of(steps));
	}

	@Test
	void 전체에서_탄_시간과_환승_걷기를_빼면_나머지다() {
		Route route = route("SUBWAY", 40 * 60,
			step("SUBWAY", 15 * 60, new Vehicle("9호선", "급행")),
			step("WALKING", 3 * 60),
			step("SUBWAY", 10 * 60, new Vehicle("2호선", "일반")));

		KakaoBreakdown breakdown = KakaoBreakdown.of(route);

		assertThat(breakdown.total()).isEqualTo(40.0);
		assertThat(breakdown.ride()).isEqualTo(25.0);
		assertThat(breakdown.transferWalk()).isEqualTo(3.0);
		assertThat(breakdown.rest()).isEqualTo(12.0);
		assertThat(breakdown.express()).isTrue();
		assertThat(breakdown.lines()).isEqualTo("9호선(급행) > 2호선");
	}

	@Test
	void 가장_빠른_경로와_지하철만_타는_가장_빠른_경로를_따로_고른다() {
		Route subwaySlow = route("SUBWAY", 50 * 60, step("SUBWAY", 30 * 60, new Vehicle("1호선", "일반")));
		Route bus = route("BUS", 35 * 60, step("BUS", 25 * 60, new Vehicle("472", "간선")));
		Route subwayFast = route("SUBWAY", 45 * 60, step("SUBWAY", 30 * 60, new Vehicle("2호선", "일반")));
		List<Route> routes = List.of(subwaySlow, bus, subwayFast);

		assertThat(KakaoBreakdown.fastest(routes)).get()
			.satisfies(fastest -> assertThat(fastest.type()).isEqualTo("BUS"));
		assertThat(KakaoBreakdown.fastestSubway(routes)).get()
			.satisfies(fastest -> assertThat(fastest.total()).isEqualTo(45.0));
		assertThat(KakaoBreakdown.fastestSubway(List.of(bus))).isEmpty();
	}
}
