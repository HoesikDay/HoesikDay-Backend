package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.dto.RouteResponse;
import java.util.List;

/**
 * 가는 길 캐시에 넣는 값: 정렬·변환을 마친 경로 목록.
 * <p>
 * 카카오 원본 응답이 아니라 변환한 결과를 넣어, 캐시에서 꺼낼 때 다시 계산하지 않는다.
 * 레코드·enum·숫자·문자열만 있어 나중에 Redis로 옮길 때 JSON으로 바꿀 수 있다. 목록은 바꿀 수 없는 목록이라 요청끼리 나눠 써도 안전하다.
 */
record CachedRoutes(List<RouteResponse> routes) {
}
