package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.route.client.KakaoTransitClient;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.exception.RouteException;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

/**
 * 카카오 대중교통 경로를 캐시({@link CacheConfig#TRANSIT_ROUTE})와 함께 가져온다. 확정 탭 가는 길과 장소 탭 이동 시간이 같이 쓴다.
 * <p>
 * 같은 출발·도착 좌표면 한 번 받은 결과를 두 기능이 나눠 쓴다: 가는 길에서 막 받은 "식당 → 내 집"을 장소 탭이 다시 부르지 않고,
 * 그 반대도 같다. 얼마나 지난 결과까지 쓸지(maxAge)는 부르는 쪽이 정한다. 캐시 자체의 만료는 가장 긴 maxAge(1일)에 맞춘다.
 * <p>
 * 하루 한도는 여기서 세지 않는다: 이동 시간은 한 화면에 필요한 건수를 미리 한꺼번에 확보해야 해서, 부르는 쪽이 {@link KakaoTransitQuota}로 센다.
 */
@Component
public class TransitRoutes {

	private final KakaoTransitClient kakaoTransitClient;
	private final Cache cache;
	private final Clock clock;

	public TransitRoutes(KakaoTransitClient kakaoTransitClient, CacheManager cacheManager, Clock clock) {
		this.kakaoTransitClient = kakaoTransitClient;
		this.cache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.TRANSIT_ROUTE),
			CacheConfig.TRANSIT_ROUTE + " 캐시가 없습니다.");
		this.clock = clock;
	}

	/** 캐시에 maxAge 안의 결과가 있으면 돌려준다 (카카오를 부르지 않는다) */
	public Optional<CachedRoutes> cached(LatLng from, LatLng to, Duration maxAge) {
		CachedRoutes cached = cache.get(cacheKey(from, to), CachedRoutes.class);
		return cached != null && cached.isFresh(maxAge, clock.instant()) ? Optional.of(cached) : Optional.empty();
	}

	/**
	 * 캐시에 maxAge 안의 결과가 있으면 그것을, 없거나 오래됐으면 카카오를 불러 새로 넣고 돌려준다. 한도는 부르는 쪽이 미리 확보한다.
	 * <p>
	 * {@link Cache#get(Object, java.util.concurrent.Callable)}: 같은 키는 동시에 와도 한 번만 부르고, 부르다 예외가 나면
	 * 캐시에 넣지 않는다 (카카오 장애는 다음 요청에서 다시 부른다). 경로가 없다는 결과(빈 목록)는 정상 응답이라 넣는다.
	 * 오래된 결과는 지우고 다시 받는다: 두 요청이 동시에 오래된 값을 보면 드물게 두 번 부를 수 있다 (한도는 각자 확보했다).
	 *
	 * @throws RouteException 카카오 장애·한도 초과 (503)
	 */
	public CachedRoutes fetch(LatLng from, LatLng to, Duration maxAge) {
		Optional<CachedRoutes> fresh = cached(from, to, maxAge);
		if (fresh.isPresent()) {
			return fresh.get();
		}
		String key = cacheKey(from, to);
		cache.evict(key);
		try {
			return cache.get(key, () -> new CachedRoutes(
				TransitRouteAssembler.assemble(kakaoTransitClient.find(from, to), from, to), clock.instant()));
		} catch (Cache.ValueRetrievalException e) {
			// 계산 중 난 예외는 한 번 감싸서 온다. 원래 오류(503)로 돌려준다
			if (e.getCause() instanceof RouteException routeException) {
				throw routeException;
			}
			throw e;
		}
	}

	/** 소수 다섯째 자리(약 1m)까지: 같은 회사·식당 좌표면 같은 키 */
	static String cacheKey(LatLng from, LatLng to) {
		return String.format(Locale.ROOT, "%.5f,%.5f>%.5f,%.5f", from.latitude(), from.longitude(), to.latitude(),
			to.longitude());
	}
}
