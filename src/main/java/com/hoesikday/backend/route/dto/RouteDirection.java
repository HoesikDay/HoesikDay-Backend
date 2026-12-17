package com.hoesikday.backend.route.dto;

/** 가는 길 방향 (확정 탭의 두 줄) */
public enum RouteDirection {
	/** 회사 → 식당: 내 출발 회사에서 확정된 장소까지 */
	PLACE,
	/** 식당 → 집: 확정된 장소에서 내 집까지 */
	HOME
}
