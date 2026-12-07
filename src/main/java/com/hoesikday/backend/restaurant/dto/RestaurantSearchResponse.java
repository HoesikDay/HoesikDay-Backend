package com.hoesikday.backend.restaurant.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "음식점 검색 결과 (회식 회사에서 가까운 순)")
public record RestaurantSearchResponse(
	@Schema(description = "현재 페이지 (1부터)", example = "1")
	int page,

	@Schema(description = "다음 페이지가 있는지", example = "true")
	boolean hasNext,

	@Schema(description = "이번 페이지의 음식점")
	List<RestaurantResponse> restaurants
) {

	public static RestaurantSearchResponse empty(int page) {
		return new RestaurantSearchResponse(page, false, List.of());
	}
}
