package com.hoesikday.backend.route.service;

import java.time.Duration;
import java.time.Instant;

/**
 * 장소 탭 이동 시간용 캐시 값: 가장 빠른 경로의 분(대중교통 경로가 없으면 null)과 카카오에서 받은 시각.
 * 한 번에 100건 넘게 읽으므로, 약 4KB인 경로 전체 대신 필요한 값만 저장
 */
public record CachedTravelTime(Integer minutes, Instant fetchedAt) {

	static CachedTravelTime of(CachedRoutes routes) {
		return new CachedTravelTime(routes.fastestMinutes().isPresent() ? routes.fastestMinutes().getAsInt() : null,
			routes.fetchedAt());
	}

	boolean isFresh(Duration maxAge, Instant now) {
		return fetchedAt.plus(maxAge).isAfter(now);
	}
}
