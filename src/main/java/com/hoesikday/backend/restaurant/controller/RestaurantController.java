package com.hoesikday.backend.restaurant.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.restaurant.dto.NearbyRestaurantSearchResponse;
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
@RequestMapping("/api")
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
	@GetMapping("/rooms/{roomId}/restaurants")
	public ApiResponse<RestaurantSearchResponse> search(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "가게 이름 검색어", example = "숯불갈비")
		@RequestParam(defaultValue = "") @Size(max = 50, message = "검색어는 50자 이하로 입력하세요.") String query,
		@Parameter(description = "페이지 (1부터)", example = "1")
		@RequestParam(defaultValue = "1") @Min(value = 1, message = "page는 1 이상이어야 합니다.")
		@Max(value = 100, message = "page는 100 이하여야 합니다.") int page) {
		return ApiResponse.ok(restaurantService.search(userId, roomId, query, page));
	}

	@Operation(
		summary = "음식점 검색 (회식 만들기 단계, 회식방 없이)",
		description = """
			회식 만들기의 장소 단계에서 가게 이름으로 음식점을 찾습니다. 아직 회식방이 없을 때 씁니다.
			로그인 없이 호출할 수 있습니다 (처음 쓰는 방장은 아직 토큰이 없습니다).

			- 가게 이름에 검색어가 들어간 영업 중인 가게를 **회사 주소(`addressKey`)에서 가까운 순**으로 줍니다.
			  `addressKey`는 회식 만들기 회사 단계에서 고른 주소 검색 결과의 값입니다.
			- 한 페이지 20건. `hasNext`가 true면 `page`를 늘려 다음 결과를 받습니다.
			- 검색어가 비어 있으면 빈 결과입니다 (이때는 `addressKey`도 확인하지 않습니다).
			- 응답은 회식방 음식점 검색(`GET /api/rooms/{roomId}/restaurants`)과 같은 모양이고, 회식방이 없으므로
			  `added`·`canAdd`만 없습니다 (만드는 사람이 방장이라 언제나 올릴 수 있습니다).
			- 고른 가게는 회식을 만든 뒤(`POST /api/rooms`) 장소 후보 추가에 `restaurantId`로 올립니다.
			  같은 가게를 두 번 고르지 않게 화면에서 막습니다 (두 번 올리면 409 `VOTE_409_4`).
			- 회식방이 생긴 뒤의 장소 탭은 `GET /api/rooms/{roomId}/restaurants`를 씁니다 (회식 회사 기준, `added`·`canAdd` 포함).
			- `addressKey`가 없거나 형식이 틀리면 400 `ADDRESS_400_3`, 좌표가 없는 주소면 400 `ADDRESS_400_2`,
			  행안부 좌표 API 장애면 503 `ADDRESS_503_2`입니다.
			""")
	@GetMapping("/restaurants")
	public ApiResponse<NearbyRestaurantSearchResponse> searchNearAddress(
		@Parameter(description = "회사 주소 식별값 (주소 검색 결과의 addressKey)", example = "1168010100-116803122010-0-152-0")
		@RequestParam(defaultValue = "") String addressKey,
		@Parameter(description = "가게 이름 검색어", example = "숯불갈비")
		@RequestParam(defaultValue = "") @Size(max = 50, message = "검색어는 50자 이하로 입력하세요.") String query,
		@Parameter(description = "페이지 (1부터)", example = "1")
		@RequestParam(defaultValue = "1") @Min(value = 1, message = "page는 1 이상이어야 합니다.")
		@Max(value = 100, message = "page는 100 이하여야 합니다.") int page) {
		return ApiResponse.ok(restaurantService.searchNearAddress(addressKey, query, page));
	}
}
