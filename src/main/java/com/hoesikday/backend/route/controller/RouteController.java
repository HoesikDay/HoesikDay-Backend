package com.hoesikday.backend.route.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.route.dto.RouteDirection;
import com.hoesikday.backend.route.dto.RoutesResponse;
import com.hoesikday.backend.route.service.RouteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "가는 길", description = "확정 탭: 회사 → 확정 장소, 확정 장소 → 내 집 대중교통 경로")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/routes")
public class RouteController {

	private final RouteService routeService;

	@Operation(
		summary = "가는 길 (대중교통 경로·집까지 택시비)",
		description = """
			- `PLACE`: 내 출발 회사 → 확정 장소, `HOME`: 확정 장소 → 내 집
			- 카카오맵 대중교통 길찾기 결과, 화면에 "경로 정보: 카카오 길찾기" 표시 필요
			- 호출 시점 기준 경로, 같은 출발지와 도착지는 최대 1시간 동안 재사용
			- 총 시간이 짧은 순으로 모든 경로 반환, 경로가 없으면 빈 목록
			- `minutes`는 걷는 시간 포함, 대기 시간 제외이며 `legs`의 합과 동일
			- 막차는 장소 후보 이동 시간 API(`/venue-candidates/travel-times`)의 `myLastTrain` 사용
			- `taxi`는 `HOME`에만 포함, 회식이 끝나는 시각 기준이며 심야 할증 포함
			  - `source: KAKAO`: 카카오모빌리티 요금 + 심야 할증
			  - `source: ESTIMATE`: 카카오 요금을 받을 수 없을 때 직선거리로 추정, 화면에 "추정" 표시 필요

			**오류**
			- 400 `ROUTE_400_1`: `HOME`인데 집 정보 없음
			- 400 `ROUTE_400_2`: 회사나 장소의 위치를 알 수 없음
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 409 `ROUTE_409`: 확정 전
			- 409 `ROUTE_409_2`: 회식 날짜가 지남
			- 503 `ROUTE_503`: 카카오 장애 또는 오늘 한도 초과
			""")
	@GetMapping
	public ApiResponse<RoutesResponse> getRoutes(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "방향: PLACE(회사 → 장소) / HOME(장소 → 집)", example = "PLACE")
		@RequestParam RouteDirection to) {
		return ApiResponse.ok(routeService.getRoutes(userId, roomId, to));
	}
}
