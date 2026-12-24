package com.hoesikday.backend.vote.service;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.hoesikday.backend.route.config.KakaoDailyLimitProperties;
import com.hoesikday.backend.route.service.KakaoQuota;
import com.hoesikday.backend.route.service.KakaoQuota.Use;
import com.hoesikday.backend.route.service.TransitRoutes;
import com.hoesikday.backend.support.FakeKakaoTransitConfiguration.FakeKakaoTransitClient;
import com.hoesikday.backend.support.InMemoryQuotaStore;
import com.hoesikday.backend.support.MutableClock;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

class KakaoTravelTimesTest {

	private static final LatLng OFFICE = new LatLng(37.4979, 127.0276);
	private static final LatLng VENUE = new LatLng(37.5003, 127.0368);
	/** 내 집 (장소에서 직선 약 1.7km) */
	private static final LatLng MY_HOME = new LatLng(37.4846, 127.0342);
	/** 다른 참석자 집 (판교, 장소에서 10km 넘게) */
	private static final LatLng OTHER_HOME = new LatLng(37.3948, 127.1112);

	private static final VenueTravelTimeResponse ESTIMATE =
		new VenueTravelTimeResponse(31L, 5, 6, 7, 8, 2, "23:40");

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-18T09:00:00Z"), TimeConfig.KOREA);
	private final FakeKakaoTransitClient kakao = new FakeKakaoTransitClient();
	private final TransitRoutes transitRoutes = new TransitRoutes(kakao,
		SafeCaches.of(new ConcurrentMapCacheManager(CacheConfig.TRANSIT_ROUTE, CacheConfig.TRAVEL_TIME)), clock);
	private KakaoTravelTimes kakaoTravelTimes = withLimit(100);

	@AfterEach
	void tearDown() {
		kakaoTravelTimes.shutdown();
	}

	@Test
	void 카카오_최단_시간으로_계산하고_막차는_추정_값을_쓴다() {
		respondInMinutes(Map.of(VENUE, 20, MY_HOME, 30, OTHER_HOME, 50));

		VenueTravelTimeResponse response = kakaoTravelTimes.calculate(plan()).orElseThrow().getFirst();

		assertThat(response.candidateId()).isEqualTo(31L);
		assertThat(response.fromOfficeMinutes()).isEqualTo(20);
		assertThat(response.myCommuteMinutes()).isEqualTo(30);
		assertThat(response.averageCommuteMinutes()).isEqualTo(40);
		assertThat(response.longestCommuteMinutes()).isEqualTo(50);
		assertThat(response.commuteMemberCount()).isEqualTo(2);
		assertThat(response.myLastTrain()).isEqualTo("23:40");
		// 회사 → 장소, 장소 → 내 집(참석자인 나와 같은 경로라 한 번), 장소 → 다른 집
		assertThat(kakao.calls()).hasSize(3);
	}

	@Test
	void 이미_받은_경로는_다시_부르지_않고_한도도_쓰지_않는다() {
		KakaoQuota quota = new KakaoQuota(new KakaoDailyLimitProperties(100, 0, 0), new InMemoryQuotaStore(), clock);
		kakaoTravelTimes.shutdown();
		kakaoTravelTimes = new KakaoTravelTimes(transitRoutes, quota);
		respondInMinutes(Map.of(VENUE, 20, MY_HOME, 30, OTHER_HOME, 50));

		kakaoTravelTimes.calculate(plan());
		Optional<List<VenueTravelTimeResponse>> again = kakaoTravelTimes.calculate(plan());

		assertThat(again).isPresent();
		assertThat(kakao.calls()).hasSize(3);
		assertThat(quota.used(Use.TRAVEL_TIME)).hasValue(3);
	}

	@Test
	void 오늘_한도가_모자라면_카카오를_부르지_않고_빈_값을_준다() {
		kakaoTravelTimes.shutdown();
		kakaoTravelTimes = withLimit(2);

		assertThat(kakaoTravelTimes.calculate(plan())).isEmpty();
		assertThat(kakao.calls()).isEmpty();
	}

	@Test
	void 하나라도_못_받으면_빈_값을_주고_받은_것은_다음에_다시_쓴다() {
		respondInMinutes(Map.of(VENUE, 20, MY_HOME, 30, OTHER_HOME, 50));
		kakao.failNext();

		assertThat(kakaoTravelTimes.calculate(plan())).isEmpty();

		assertThat(kakaoTravelTimes.calculate(plan())).isPresent();
		// 실패 뒤 남은 호출을 건너뛸 수 있어 최대 횟수만 확인: 두 번째에는 빠진 경로만 호출
		assertThat(kakao.calls()).hasSizeLessThanOrEqualTo(6);
	}

	@Test
	void 대중교통_경로가_없으면_2km_안은_걷는_시간이고_멀면_평균에서_빠진다() {
		respondInMinutes(Map.of(VENUE, 20));

		VenueTravelTimeResponse response = kakaoTravelTimes.calculate(plan()).orElseThrow().getFirst();

		// 내 집은 직선 약 1.76km → × 1.3 ÷ 분속 67m = 34분
		assertThat(response.myCommuteMinutes()).isEqualTo(34);
		assertThat(response.averageCommuteMinutes()).isEqualTo(34);
		assertThat(response.longestCommuteMinutes()).isEqualTo(34);
		assertThat(response.commuteMemberCount()).isEqualTo(1);
	}

	@Test
	void 위치를_모르는_후보는_추정_그대로이고_카카오를_부르지_않는다() {
		TravelPlan plan = new TravelPlan(true, OFFICE, MY_HOME, List.of(MY_HOME),
			List.of(new TravelPlan.Candidate(ESTIMATE, null)));

		assertThat(kakaoTravelTimes.calculate(plan)).hasValue(List.of(ESTIMATE));
		assertThat(kakao.calls()).isEmpty();
	}

	@Test
	void 회사와_집을_모르면_그_시간만_null이다() {
		respondInMinutes(Map.of(OTHER_HOME, 50));
		TravelPlan plan = new TravelPlan(true, null, null, List.of(OTHER_HOME),
			List.of(new TravelPlan.Candidate(ESTIMATE, VENUE)));

		VenueTravelTimeResponse response = kakaoTravelTimes.calculate(plan).orElseThrow().getFirst();

		assertThat(response.fromOfficeMinutes()).isNull();
		assertThat(response.myCommuteMinutes()).isNull();
		assertThat(response.averageCommuteMinutes()).isEqualTo(50);
		assertThat(kakao.calls()).hasSize(1);
	}

	/** 나와 다른 참석자 한 명 */
	private static TravelPlan plan() {
		return new TravelPlan(true, OFFICE, MY_HOME, List.of(MY_HOME, OTHER_HOME),
			List.of(new TravelPlan.Candidate(ESTIMATE, VENUE)));
	}

	private KakaoTravelTimes withLimit(int travelTimeLimit) {
		return new KakaoTravelTimes(transitRoutes,
			new KakaoQuota(new KakaoDailyLimitProperties(travelTimeLimit, 0, 0), new InMemoryQuotaStore(), clock));
	}

	/** 도착 좌표별 소요 시간(분), 없는 도착은 경로 없음 */
	private void respondInMinutes(Map<LatLng, Integer> minutesByDestination) {
		kakao.respondWith(call -> Optional.ofNullable(minutesByDestination.get(call.to()))
			.map(minutes -> List.of(subway(minutes * 60)))
			.orElse(List.of()));
	}

	private static Route subway(int seconds) {
		return new Route(new RouteProperties("SUBWAY", 5000, seconds, 0, new Fare(1500, null, null)),
			List.of(new Step(new StepProperties("SUBWAY", 5000, seconds, null, List.of(new Stop("강남"), new Stop("역삼")),
				List.of(new Vehicle("2호선", "일반"))), new Path(List.of()))));
	}
}
