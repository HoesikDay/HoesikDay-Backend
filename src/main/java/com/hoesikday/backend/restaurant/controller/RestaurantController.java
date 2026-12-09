package com.hoesikday.backend.restaurant.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.restaurant.dto.RestaurantSearchResponse;
import com.hoesikday.backend.restaurant.service.RestaurantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "음식점", description = "장소 후보로 올릴 음식점 검색 (우리 DB, 서울 공공데이터)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/restaurants")
public class RestaurantController {

	private final RestaurantService restaurantService;

	@Operation(
		summary = "음식점 검색",
		description = """
			장소 후보 추가 시트에서 가게 이름으로 음식점을 찾습니다. **참여 중인 회식**에서만 쓸 수 있습니다.

			- 가게 이름에 검색어가 들어간 영업 중인 가게를 **이 회식 회사에서 가까운 순**으로 줍니다.
			- 한 페이지 20건. `hasNext`가 true면 `page`를 늘려 다음 결과를 받습니다.
			- 검색어가 비어 있으면 빈 결과입니다.
			- 가까운 역은 가게에서 2km 안의 가장 가까운 역입니다. 도보 시간은 주지 않습니다.
			- `added: true`면 이미 이 회식의 후보입니다 (다시 올리면 409 `VOTE_409_4`).
			- `canAdd`는 지금 내가 후보를 올릴 수 있는지입니다(공식 회식은 방장만, 번개는 누구나, 확정된 동안은 아무도). false면 올리기 버튼을 숨깁니다. 검색어가 비어 있어도 줍니다.
			- 찾는 가게가 없으면 장소 후보 추가의 직접 입력을 씁니다.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@GetMapping
	public ApiResponse<RestaurantSearchResponse> search(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "가게 이름 검색어", example = "숯불갈비")
		@RequestParam(defaultValue = "") @Size(max = 50, message = "검색어는 50자 이하로 입력하세요.") String query,
		@Parameter(description = "페이지 (1부터)", example = "1")
		@RequestParam(defaultValue = "1") @Min(value = 1, message = "page는 1 이상이어야 합니다.")
		@Max(value = 100, message = "page는 100 이하여야 합니다.") int page) {
		return ApiResponse.ok(restaurantService.search(userId, roomId, query, page));
	}
}
