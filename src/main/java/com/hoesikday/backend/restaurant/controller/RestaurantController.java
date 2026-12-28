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
			- 참여자만 가능, 영업 중인 가게를 이 회식의 회사에서 가까운 순으로 조회
			- 한 페이지 20건, `hasNext`가 true면 `page`를 늘려 다음 결과 조회
			- 검색어가 비어 있으면 빈 결과 (`canAdd`는 포함)
			- `added`: 이미 후보인 가게, 다시 올리면 409 `VOTE_409_4`
			- `canAdd`: 내가 후보를 올릴 수 있는지, false면 올리기 버튼 숨김
			- 찾는 가게가 없으면 장소 후보 추가의 직접 입력 사용

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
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
			- 회식방이 생기기 전 회식 만들기 단계용, 토큰 불필요
			- 영업 중인 가게를 회사 주소(`addressKey`)에서 가까운 순으로 조회
			- 한 페이지 20건, `hasNext`가 true면 `page`를 늘려 다음 결과 조회
			- 검색어가 비어 있으면 빈 결과
			- 고른 가게는 회식 생성 후 장소 후보 추가에 `restaurantId`로 전송, 같은 가게를 두 번 올리면 409 `VOTE_409_4`
			- 회식방이 생긴 뒤에는 `GET /api/rooms/{roomId}/restaurants` 사용

			**오류**
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 400 `ADDRESS_400_3`: `addressKey`가 없거나 형식이 틀림
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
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
