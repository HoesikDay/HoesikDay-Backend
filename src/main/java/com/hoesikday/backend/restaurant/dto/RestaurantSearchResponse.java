package com.hoesikday.backend.restaurant.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "음식점 검색 결과 (회식 회사에서 가까운 순)")
public record RestaurantSearchResponse(
	@Schema(description = "현재 페이지 (1부터)", example = "1")
	int page,

	@Schema(description = "다음 페이지가 있는지", example = "true")
	boolean hasNext,

	@Schema(description = "내가 장소 후보를 올릴 수 있는지 (공식 = 방장만, 번개 = 전원, 확정된 회식이면 false). "
		+ "false면 후보로 올리기 버튼(책갈피)을 숨긴다", example = "true")
	boolean canAdd,

	@Schema(description = "이번 페이지의 음식점")
	List<RestaurantResponse> restaurants
) {

	public static RestaurantSearchResponse empty(int page, boolean canAdd) {
		return new RestaurantSearchResponse(page, false, canAdd, List.of());
	}
}
