package com.hoesikday.backend.area.controller;

import com.hoesikday.backend.area.dto.AreaRestaurantsResponse;
import com.hoesikday.backend.area.dto.AreasResponse;
import com.hoesikday.backend.area.service.AreaService;
import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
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

@Tag(name = "추천 동네", description = "장소 탭의 \"여기서 모이면 공평해요\"와 동네 음식점 목록")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/areas")
public class AreaController {

	private final AreaService areaService;

	@Operation(
		summary = "추천 동네",
		description = """
			참석자가 집에 가기 편한 동네(지하철역)를 최대 5곳 추천합니다. **참여 중인 회식**에서만 쓸 수 있습니다.

			- 동네는 지하철역 묶음입니다 (호선만 다른 같은 역은 하나).
			- 시간은 장소 후보 이동 시간(`.../venue-candidates/travel-times`)과 같은 기준입니다: **역 사이 지하철 시간만** 계산한
			  추정치(도보·배차 간격·버스 제외), 분은 반올림.
			  - `fromOfficeMinutes`: **내 출발 회사**(이 회식에서 고른 회사, 좌표가 없으면 회식 회사)의 가까운 역 → 그 역.
			    역이 없거나 지하철로 이어지지 않으면 null
			  - `averageCommuteMinutes`·`longestCommuteMinutes`: 그 역 → 참석자 집 역의 평균·최장
			- 귀가에는 **지금 참석 중이고 집 정보가 있는 멤버**만 들어갑니다(`commuteMemberCount`명). 다른 멤버의 개별 시간은 주지 않습니다.
			- 순서: 귀가 평균 짧은 순 → 최장 짧은 순.
			- 고르는 역
			  - **회식 회사**에서 30분 안 (회식에 회사 좌표가 없으면 이 조건 없이 고릅니다).
			    고르는 조건과 순서는 회식 회사 기준이라 모든 멤버가 같은 목록을 보고, `fromOfficeMinutes`만 사람마다 다릅니다.
			  - 역에서 1km 안에 영업 중인 가게가 100곳 이상 (음식점 데이터는 서울만 있어 경기·인천 역은 나오지 않습니다)
			  - 귀가에 들어간 참석자 모두가 지하철로 갈 수 있는 역
			- 집 정보가 있는 참석자가 없으면 `commuteMemberCount: 0`, 빈 목록입니다.
			- "이 동네 가게 보기"는 `GET /api/rooms/{roomId}/areas/{stationId}/restaurants`입니다.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@GetMapping
	public ApiResponse<AreasResponse> recommend(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(areaService.recommend(userId, roomId));
	}

	@Operation(
		summary = "동네 음식점 목록",
		description = """
			"이 동네 가게 보기": 역에서 1km 안의 영업 중인 가게를 **역에서 가까운 순**으로 봅니다. **참여 중인 회식**에서만 쓸 수 있습니다.

			- 역 묶음(호선만 다른 같은 역)의 어느 역에서든 1km 안이면 나오고, 거리(`distanceMeters`)는 그중 가장 가까운 역까지입니다.
			- 추천 목록에 없는 역도 볼 수 있습니다. `stationId`는 묶음의 어느 역 ID든 됩니다(응답의 `station`은 대표 역).
			- `query`로 가게 이름을 검색할 수 있습니다. 이름에 검색어가 들어 있으면(앞·중간·끝, 대소문자 무시) 나옵니다. 없거나 공백뿐이면 모든 가게입니다. 메뉴·주소로는 찾지 않습니다.
			- `category`로 종류를 고를 수 있습니다(없으면 모든 종류). `query`와 함께 쓸 수 있습니다.
			- 한 페이지 20건. `hasNext`가 true면 `page`를 늘려 다음 결과를 받습니다.
			- 가게마다 붙는 가까운 역(`nearestStation`)은 기준 역과 다를 수 있습니다(1km 끝의 가게는 옆 역이 더 가깝습니다).
			- `added: true`면 이미 이 회식의 후보입니다. 고른 가게는 장소 후보 추가(`restaurantId`)로 올립니다.
			- `canAdd`는 지금 내가 후보를 올릴 수 있는지입니다(공식 회식은 방장만, 번개는 누구나, 확정된 동안은 아무도). false면 올리기 버튼을 숨깁니다.
			- 참여 중이 아니면 404 `ROOM_404`, 없는 역이면 404 `TRANSIT_404_1`입니다.
			""")
	@GetMapping("/{stationId}/restaurants")
	public ApiResponse<AreaRestaurantsResponse> restaurants(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "역 ID (추천 동네의 stationId)", example = "21") @PathVariable Long stationId,
		@Parameter(description = "종류 (없으면 모든 종류)", example = "MEAT")
		@RequestParam(required = false) RestaurantCategory category,
		@Parameter(description = "가게 이름 검색어 (없으면 모든 가게)", example = "곱창")
		@RequestParam(defaultValue = "") @Size(max = 50, message = "검색어는 50자 이하로 입력하세요.") String query,
		@Parameter(description = "페이지 (1부터)", example = "1")
		@RequestParam(defaultValue = "1") @Min(value = 1, message = "page는 1 이상이어야 합니다.")
		@Max(value = 100, message = "page는 100 이하여야 합니다.") int page) {
		return ApiResponse.ok(areaService.restaurants(userId, roomId, stationId, category, query, page));
	}
}
