package com.hoesikday.backend.route.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "가는 길 (확정 탭)")
public record RoutesResponse(

	@Schema(description = "카카오맵 길찾기 링크 (출발·도착 좌표로 만든다)",
		example = "https://map.kakao.com/link/by/traffic/%ED%9A%8C%EC%82%AC,37.50002,127.03651/"
			+ "%EC%97%AD%EC%82%BC%20%EC%88%AF%EB%B6%88%EA%B0%88%EB%B9%84,37.5003,127.0368")
	String mapUrl,

	@Schema(description = "경로. 총 시간이 짧은 순 (첫 번째가 최적). 경로가 없으면 빈 목록")
	List<RouteResponse> routes,

	@Schema(description = "확정 장소 → 내 집 택시비. 집에 가는 길(to=HOME)에만 있고, 회사에서 가는 길(PLACE)은 null",
		nullable = true)
	TaxiFareResponse taxi
) {
}
