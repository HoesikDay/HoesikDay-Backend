package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.route.client.KakaoTaxiFareClient;
import com.hoesikday.backend.route.client.LatLng;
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
 * 카카오모빌리티 택시 요금을 하루 한도 안에서 받고, 같은 장소·집·출발 시각이면 하루 동안 다시 쓴다.
 * <p>
 * 출발 시각이 회식이 끝나는 시각으로 정해져 있어 다시 불러도 같은 값이 나오므로 캐시해도 된다 (가는 길처럼 "지금" 기준이 아니다).
 * 실패(한도 초과 포함)는 캐시에 넣지 않는다: 다음에 열 때 다시 부른다.
 * <p>
 * 캐시 확인({@link #cached})을 부르기({@link #fare})와 나눈 이유: 회식이 끝난 뒤에는 카카오가 지난 출발 시각을 받지 않아 새로 부를 수 없지만,
 * 막차를 놓쳐 택시비를 보는 때가 바로 그때다. 끝나기 전에 받아 둔 요금이 있으면 그것을 쓴다.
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

	/** 받아 둔 카카오 택시 요금 (원, 심야 할증 없음). 카카오를 부르지 않는다 */
	public Optional<Integer> cached(LatLng from, LatLng to, LocalDateTime departure) {
		return Optional.ofNullable(cache.get(cacheKey(from, to, departure), Integer.class));
	}

	/**
	 * 받아 둔 요금이 있으면 그것을, 없으면 카카오에서 받아 캐시에 넣고 돌려준다.
	 *
	 * @param departure 출발 시각. 지금보다 뒤여야 한다 (카카오가 지난 시각을 받지 않는다)
	 * @return 카카오 택시 요금 (원, 심야 할증 없음)
	 * @throws RouteException 오늘 한도를 다 썼거나 카카오에서 받지 못하면 503
	 */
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

	/** 좌표는 가는 길 캐시와 같은 자리수(약 1m), 출발 시각은 분까지 */
	static String cacheKey(LatLng from, LatLng to, LocalDateTime departure) {
		return TransitRoutes.cacheKey(from, to) + "@" + KEY_TIME.format(departure);
	}
}
