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
			- 참석자가 집에 가기 편한 동네(지하철역 묶음)를 최대 5곳 추천, 귀가 평균 → 최장 시간이 짧은 순
			- 지금 참석 중이고 집 정보가 있는 멤버만 귀가 시간에 포함(`commuteMemberCount`명), 없으면 빈 목록
			- 회식 회사에서 30분 안, 1km 안에 영업 중인 가게가 100곳 이상, 참석자 모두 지하철로 갈 수 있는 역만 추천
			- 시간은 역 사이 지하철 시간만 계산한 추정치 (도보·배차 간격·버스 제외)
			- 추천 목록은 모든 멤버가 같고, `fromOfficeMinutes`만 내 출발 회사 기준
			- 음식점 데이터가 서울만 있어 경기·인천 역은 제외

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@GetMapping
	public ApiResponse<AreasResponse> recommend(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(areaService.recommend(userId, roomId));
	}

	@Operation(
		summary = "동네 음식점 목록",
		description = """
			- 역에서 1km 안의 영업 중인 가게를 가까운 순으로 조회, 한 페이지 20건
			- 추천 목록에 없는 역도 조회 가능, 호선만 다른 같은 역은 하나로 처리
			- `query`: 가게 이름 검색 (부분 일치, 대소문자 무시), 없거나 공백이면 모든 가게
			- `category`: 음식 종류, 없으면 모든 종류
			- `nearestStation`은 가게에서 가장 가까운 역이라 기준 역과 다를 수 있음
			- `added`: 이미 이 회식의 후보인지 여부
			- `canAdd`: 내가 후보를 추가할 수 있는지 여부 (공식 회식은 방장만, 번개는 전원, 확정 후 불가)

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `TRANSIT_404_1`: 없는 역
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
