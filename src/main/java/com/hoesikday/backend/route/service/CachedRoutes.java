package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.dto.RouteResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;

/**
 * 카카오 대중교통 캐시 값: 변환을 마친 경로(빠른 순, 없으면 빈 목록)와 받은 시각.
 * 가는 길(1시간)과 장소 탭 이동 시간(1일)의 재사용 기간이 달라 받은 시각도 함께 저장.
 * Redis에 JSON으로 저장하므로 JSON으로 변환할 수 있는 타입만 사용
 */
public record CachedRoutes(List<RouteResponse> routes, Instant fetchedAt) {

	public CachedRoutes {
		routes = List.copyOf(routes);
	}

	boolean isFresh(Duration maxAge, Instant now) {
		return fetchedAt.plus(maxAge).isAfter(now);
	}

	/** 걷기 포함, 대기 시간 제외. 경로가 없으면 빈 값 */
	public OptionalInt fastestMinutes() {
		return routes.isEmpty() ? OptionalInt.empty() : OptionalInt.of(routes.getFirst().minutes());
	}
}
