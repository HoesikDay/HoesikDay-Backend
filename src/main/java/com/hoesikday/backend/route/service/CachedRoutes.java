package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.dto.RouteResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;

/**
 * 카카오 대중교통 캐시에 넣는 값: 정렬·변환을 마친 경로 목록과 카카오에서 받은 시각.
 * <p>
 * 카카오 원본 응답이 아니라 변환한 결과를 넣어, 캐시에서 꺼낼 때 다시 계산하지 않는다.
 * 레코드·enum·숫자·문자열·시각만 있어 나중에 Redis로 옮길 때 JSON으로 바꿀 수 있다. 목록은 바꿀 수 없는 목록이라 요청끼리 나눠 써도 안전하다.
 * <p>
 * 받은 시각을 함께 두는 이유: 가는 길(1시간)과 장소 탭 이동 시간(1일)이 같은 캐시를 쓰면서, 얼마나 지난 결과까지 쓸지는 기능마다 다르다.
 *
 * @param routes 빠른 순 경로. 대중교통 경로가 없으면 빈 목록
 * @param fetchedAt 카카오에서 받은 시각
 */
public record CachedRoutes(List<RouteResponse> routes, Instant fetchedAt) {

	public CachedRoutes {
		routes = List.copyOf(routes);
	}

	/** 받은 지 maxAge가 지나지 않았는지 */
	boolean isFresh(Duration maxAge, Instant now) {
		return fetchedAt.plus(maxAge).isAfter(now);
	}

	/** 가장 빠른 경로의 분 (걷기 포함, 기다리는 시간 제외). 경로가 없으면 빈 값 */
	public OptionalInt fastestMinutes() {
		return routes.isEmpty() ? OptionalInt.empty() : OptionalInt.of(routes.getFirst().minutes());
	}
}
