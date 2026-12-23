package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.client.KakaoTaxiFareClient;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.route.service.KakaoQuota.Use;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Optional;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

/**
 * 카카오모빌리티 택시 요금을 하루 한도 안에서 조회. 출발 시각이 회식이 끝나는 시각으로 고정되어 하루 동안 재사용.
 * 카카오는 지난 출발 시각을 받지 않으므로, 회식이 끝난 뒤에도 미리 받아 둔 요금을 쓰도록 cached와 fare를 분리.
 * 실패는 캐시에 저장하지 않아 다음 요청에서 다시 호출
 */
@Component
public class KakaoTaxiFares {

	private static final DateTimeFormatter KEY_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

	private final KakaoTaxiFareClient client;
	private final KakaoQuota quota;
	private final Cache cache;

	public KakaoTaxiFares(KakaoTaxiFareClient client, KakaoQuota quota, CacheManager cacheManager) {
		this.client = client;
		this.quota = quota;
		this.cache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.TAXI_FARE),
			CacheConfig.TAXI_FARE + " 캐시가 없습니다.");
	}

	/** 카카오 호출 없이 캐시만 확인, 심야 할증을 뺀 요금 (원) */
	public Optional<Integer> cached(LatLng from, LatLng to, LocalDateTime departure) {
		return Optional.ofNullable(cache.get(cacheKey(from, to, departure), Integer.class));
	}

	/** 캐시에 없으면 카카오에서 조회. departure는 현재보다 뒤여야 하고, 반환값은 심야 할증을 뺀 요금 (원) */
	public int fare(LatLng from, LatLng to, LocalDateTime departure) {
		Optional<Integer> cached = cached(from, to, departure);
		if (cached.isPresent()) {
			return cached.get();
		}
		if (!quota.tryAcquire(Use.TAXI_FARE, 1)) {
			throw new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
		}
		int fare = client.taxiFare(from, to, departure);
		cache.put(cacheKey(from, to, departure), fare);
		return fare;
	}

	/** 좌표는 가는 길 캐시와 같은 자릿수(약 1m), 출발 시각은 분 단위 */
	static String cacheKey(LatLng from, LatLng to, LocalDateTime departure) {
		return TransitRoutes.cacheKey(from, to) + "@" + KEY_TIME.format(departure);
	}
}
