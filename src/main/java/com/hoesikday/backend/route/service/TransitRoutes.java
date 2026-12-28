package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.cache.SafeCache;
import com.hoesikday.backend.global.cache.SafeCaches;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.client.KakaoTransitClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 카카오 대중교통 경로를 캐시와 함께 조회, 확정 탭 가는 길과 장소 탭 이동 시간이 결과를 공유.
 * 재사용 기간(maxAge)은 호출하는 쪽에서 지정, 캐시 만료는 가장 긴 1일.
 * 이동 시간은 필요한 건수를 한 번에 확보해야 해서, 하루 한도도 호출하는 쪽에서 KakaoQuota로 확인
 */
@Component
public class TransitRoutes {

	/** 출발·도착 한 쌍 */
	public record Leg(LatLng from, LatLng to) {
	}

	private final KakaoTransitClient kakaoTransitClient;
	private final SafeCache<CachedRoutes> routeCache;
	private final SafeCache<CachedTravelTime> travelTimeCache;
	private final Clock clock;

	public TransitRoutes(KakaoTransitClient kakaoTransitClient, SafeCaches caches, Clock clock) {
		this.kakaoTransitClient = kakaoTransitClient;
		this.routeCache = caches.get(CacheConfig.TRANSIT_ROUTE, CachedRoutes.class);
		this.travelTimeCache = caches.get(CacheConfig.TRAVEL_TIME, CachedTravelTime.class);
		this.clock = clock;
	}

	/** 카카오 호출 없이 maxAge 안의 캐시만 확인 */
	public Optional<CachedRoutes> cached(LatLng from, LatLng to, Duration maxAge) {
		Instant now = clock.instant();
		return routeCache.get(cacheKey(from, to)).filter(routes -> routes.isFresh(maxAge, now));
	}

	/** 카카오 호출 없이 여러 경로의 소요 시간 캐시를 한꺼번에 확인, 없거나 오래된 경로는 결과에서 제외 */
	public Map<Leg, CachedTravelTime> cachedTravelTimes(Collection<Leg> legs, Duration maxAge) {
		Instant now = clock.instant();
		Map<String, CachedTravelTime> found = travelTimeCache.getAll(
			legs.stream().map(TransitRoutes::cacheKey).distinct().toList());
		Map<Leg, CachedTravelTime> fresh = new HashMap<>();
		for (Leg leg : legs) {
			CachedTravelTime travelTime = found.get(cacheKey(leg));
			if (travelTime != null && travelTime.isFresh(maxAge, now)) {
				fresh.put(leg, travelTime);
			}
		}
		return fresh;
	}

	/** maxAge 안의 캐시가 없으면 카카오 호출. 한도는 호출하는 쪽에서 미리 확보. 소요 시간 캐시에도 함께 저장 */
	public CachedRoutes fetch(LatLng from, LatLng to, Duration maxAge) {
		Instant now = clock.instant();
		String key = cacheKey(from, to);
		CachedRoutes routes = routeCache.getOrLoad(key, cached -> cached.isFresh(maxAge, now), () -> new CachedRoutes(
			TransitRouteAssembler.assemble(kakaoTransitClient.find(from, to), from, to), clock.instant()));
		travelTimeCache.put(key, CachedTravelTime.of(routes));
		return routes;
	}

	/** 이동 시간용 fetch */
	public CachedTravelTime fetchTravelTime(Leg leg, Duration maxAge) {
		return CachedTravelTime.of(fetch(leg.from(), leg.to(), maxAge));
	}

	private static String cacheKey(Leg leg) {
		return cacheKey(leg.from(), leg.to());
	}

	/** 소수 다섯째 자리(약 1m)까지 사용해 같은 회사·식당 좌표면 같은 키 */
	static String cacheKey(LatLng from, LatLng to) {
		return String.format(Locale.ROOT, "%.5f,%.5f>%.5f,%.5f", from.latitude(), from.longitude(), to.latitude(),
			to.longitude());
	}
}
