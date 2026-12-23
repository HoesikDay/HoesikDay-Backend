package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.client.KakaoTransitClient;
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
 * 카카오 대중교통 경로를 캐시와 함께 조회, 확정 탭 가는 길과 장소 탭 이동 시간이 결과를 공유.
 * 재사용 기간(maxAge)은 호출하는 쪽에서 지정, 캐시 만료는 가장 긴 1일.
 * 이동 시간은 필요한 건수를 한 번에 확보해야 해서, 하루 한도도 호출하는 쪽에서 KakaoQuota로 확인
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

	/** 카카오 호출 없이 maxAge 안의 캐시만 확인 */
	public Optional<CachedRoutes> cached(LatLng from, LatLng to, Duration maxAge) {
		CachedRoutes cached = cache.get(cacheKey(from, to), CachedRoutes.class);
		return cached != null && cached.isFresh(maxAge, clock.instant()) ? Optional.of(cached) : Optional.empty();
	}

	/**
	 * maxAge 안의 캐시가 없으면 카카오 호출. 한도는 호출하는 쪽에서 미리 확보.
	 * Cache.get은 같은 키를 동시에 요청해도 한 번만 호출하고, 예외가 나면 저장하지 않음 (경로 없음은 저장).
	 * 오래된 결과는 지우고 다시 받으므로, 동시 요청이면 드물게 두 번 호출 가능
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
			// 캐시가 감싼 예외에서 원래 오류(503)를 꺼내 전달
			if (e.getCause() instanceof RouteException routeException) {
				throw routeException;
			}
			throw e;
		}
	}

	/** 소수 다섯째 자리(약 1m)까지 사용해 같은 회사·식당 좌표면 같은 키 */
	static String cacheKey(LatLng from, LatLng to) {
		return String.format(Locale.ROOT, "%.5f,%.5f>%.5f,%.5f", from.latitude(), from.longitude(), to.latitude(),
			to.longitude());
	}
}
