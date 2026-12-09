package com.hoesikday.backend.restaurant.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 회식방 없이 찾은 음식점 (회사 주소에서 가까운 순). 회식방이 없으니 canAdd·added는 없다 */
@Schema(description = "음식점 검색 결과 (회식방 없이, 회사 주소에서 가까운 순)")
public record NearbyRestaurantSearchResponse(
	@Schema(description = "현재 페이지 (1부터)", example = "1")
	int page,

	@Schema(description = "다음 페이지가 있는지", example = "true")
	boolean hasNext,

	@Schema(description = "이번 페이지의 음식점")
	List<NearbyRestaurantResponse> restaurants
) {

	public static NearbyRestaurantSearchResponse empty(int page) {
		return new NearbyRestaurantSearchResponse(page, false, List.of());
	}
}
