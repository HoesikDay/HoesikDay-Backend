package com.hoesikday.backend.route.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hoesikday.backend.global.cache.SafeCaches;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Fare;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Path;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Route;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.RouteProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Step;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.StepProperties;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Stop;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse.Vehicle;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.route.service.TransitRoutes.Leg;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration.FakeKakaoTransitClient;
import com.hoesikday.backend.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/** 가는 길(1시간)과 이동 시간(1일)이 캐시를 공유하되, 재사용 기간은 따로 적용되는지 확인 */
class TransitRoutesTest {

	private static final LatLng OFFICE = new LatLng(37.4979, 127.0276);
	private static final LatLng VENUE = new LatLng(37.5003, 127.0368);

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-18T09:00:00Z"), TimeConfig.KOREA);
	private final FakeKakaoTransitClient kakao = new FakeKakaoTransitClient();
	private final TransitRoutes transitRoutes = new TransitRoutes(kakao,
		SafeCaches.of(new ConcurrentMapCacheManager(CacheConfig.TRANSIT_ROUTE, CacheConfig.TRAVEL_TIME)), clock);

	@Test
	void 받은_지_maxAge가_안_됐으면_다시_부르지_않는다() {
		kakao.respondWith(List.of(subway(600)));

		transitRoutes.fetch(OFFICE, VENUE, Duration.ofHours(1));
		clock.advance(Duration.ofMinutes(59));
		CachedRoutes again = transitRoutes.fetch(OFFICE, VENUE, Duration.ofHours(1));

		assertThat(kakao.calls()).hasSize(1);
		assertThat(again.fastestMinutes()).hasValue(10);
	}

	@Test
	void 받은_지_maxAge가_지나면_새로_받는다() {
		kakao.respondWith(List.of(subway(600)));
		transitRoutes.fetch(OFFICE, VENUE, Duration.ofHours(1));

		clock.advance(Duration.ofHours(1));
		kakao.respondWith(List.of(subway(900)));
		CachedRoutes refreshed = transitRoutes.fetch(OFFICE, VENUE, Duration.ofHours(1));

		assertThat(kakao.calls()).hasSize(2);
		assertThat(refreshed.fastestMinutes()).hasValue(15);
	}

	@Test
	void 같은_결과라도_가는_길에는_오래됐고_이동_시간에는_쓸_만하다() {
		kakao.respondWith(List.of(subway(600)));
		transitRoutes.fetch(OFFICE, VENUE, Duration.ofDays(1));

		clock.advance(Duration.ofHours(2));

		assertThat(transitRoutes.cached(OFFICE, VENUE, Duration.ofHours(1))).isEmpty();
		assertThat(transitRoutes.cached(OFFICE, VENUE, Duration.ofDays(1))).isPresent();
		assertThat(kakao.calls()).hasSize(1);
	}

	@Test
	void 소요_시간은_따로_저장하고_없거나_오래된_경로는_뺀다() {
		kakao.respondWith(List.of(subway(600)));
		transitRoutes.fetch(OFFICE, VENUE, Duration.ofDays(1));
		Leg cached = new Leg(OFFICE, VENUE);
		Leg missing = new Leg(VENUE, OFFICE);

		assertThat(transitRoutes.cachedTravelTimes(List.of(cached, missing), Duration.ofDays(1)))
			.containsOnlyKeys(cached)
			.extractingByKey(cached).extracting(CachedTravelTime::minutes).isEqualTo(10);

		clock.advance(Duration.ofDays(1));
		assertThat(transitRoutes.cachedTravelTimes(List.of(cached), Duration.ofDays(1))).isEmpty();
	}

	@Test
	void 방향이_다르면_다른_경로다() {
		transitRoutes.fetch(OFFICE, VENUE, Duration.ofDays(1));

		assertThat(transitRoutes.cached(VENUE, OFFICE, Duration.ofDays(1))).isEmpty();
	}

	@Test
	void 카카오_장애는_캐시에_남기지_않는다() {
		kakao.failNext();

		assertThatThrownBy(() -> transitRoutes.fetch(OFFICE, VENUE, Duration.ofDays(1)))
			.isInstanceOf(RouteException.class);
		assertThat(transitRoutes.cached(OFFICE, VENUE, Duration.ofDays(1))).isEmpty();
	}

	@Test
	void 경로가_없으면_가장_빠른_시간도_없다() {
		assertThat(transitRoutes.fetch(OFFICE, VENUE, Duration.ofDays(1)).fastestMinutes()).isEmpty();
	}

	/** 지하철만 타는 경로 (역 좌표 없이 시간만, 출발·도착 도보 없음) */
	static Route subway(int seconds) {
		return new Route(new RouteProperties("SUBWAY", 5000, seconds, 0, new Fare(1500, null, null)),
			List.of(new Step(new StepProperties("SUBWAY", 5000, seconds, null, List.of(new Stop("강남"), new Stop("역삼")),
				List.of(new Vehicle("2호선", "일반"))), new Path(List.of()))));
	}
}
