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
			확정된 장소까지(`to=PLACE`), 확정된 장소에서 내 집까지(`to=HOME`) 대중교통 경로를 봅니다.
			경로는 **카카오맵 대중교통 길찾기** 결과입니다. 화면에 "경로 정보: 카카오 길찾기"를 표시하세요.

			- `PLACE`: **내 출발 회사**(이 회식에서 고른 회사, 좌표가 없으면 회식 회사) → 확정 장소
			- `HOME`: 확정 장소 → **내 집** (근처역으로 등록했으면 그 역, 주소로 등록했으면 주소)
			- 장소 위치: 검색한 가게는 가게 좌표, 직접 입력은 고른 역 좌표
			- **부르는 시점 기준** 경로입니다 (출발 시각을 지정할 수 없습니다). 출발·도착 시각은 화면에서 회식 시간으로 계산합니다.
			  막차는 `GET /api/rooms/{roomId}/venue-candidates/travel-times`의 `myLastTrain`을 그대로 씁니다.
			- 경로는 **모두** 주고 **총 시간이 짧은 순**입니다 (첫 번째가 최적, 같으면 환승이 적은 순).
			  `type`(SUBWAY / BUS / BUS_AND_SUBWAY)으로 지하철·버스·버스+지하철 탭을 나눕니다. 경로가 없으면 빈 목록입니다.
			- `minutes`는 출발지·도착지까지 걷는 시간을 포함하고, 기다리는 시간은 넣지 않습니다.
			  `legs`의 분을 모두 더하면 `minutes`와 같습니다. 출발·도착 도보 구간은 카카오가 따로 주지 않아 직선거리 비율로 나눈 값입니다.
			- 노선 색과 종착역 방향은 카카오가 주지 않습니다: 색은 `lineName`·`lineType`으로 화면에서 정합니다.
			- `taxi`(`HOME`만, `PLACE`는 null): 확정 장소 → 내 집 택시비입니다. **회식이 끝나는 시각**(확정 날짜 + 시작 + 소요 시간)에 탄다고 보고
			  계산합니다. 막차가 끊길 때 "택시 타면 약 N원"으로 보여주세요.
			  - `source: KAKAO`: 카카오모빌리티 요금(실제 도로, 그 시각의 막힘) + 우리 심야 할증(22~23시·02~04시 20%, 23~02시 40%)
			  - `source: ESTIMATE`: 직선거리 × 1.3으로 어림한 서울 중형택시 요금 + 심야 할증. 화면에 "추정"을 표시하세요.
			    끝나는 시각이 이미 지났는데 끝나기 전에 받아 둔 요금이 없거나, 시작 시간이 없거나(할증 없이 계산), 오늘 택시비 한도를 다 썼거나, 카카오 장애일 때입니다.
			  - 같은 장소·집·끝나는 시각이면 하루 동안 같은 값입니다. 택시비를 받지 못해도 경로는 그대로 줍니다.
			- 같은 출발·도착은 1시간 동안 다시 쓰므로 그 사이 결과가 같습니다 (장소 탭 이동 시간에서 받은 결과도 함께 씁니다).
			- 확정 전이면 409 `ROUTE_409`, 회식 날짜가 지났으면 409 `ROUTE_409_2`(카카오를 부르지 않습니다), `HOME`인데 집 정보가 없으면 400 `ROUTE_400_1`(집 입력 안내),
			  회사·장소 위치를 알 수 없으면 400 `ROUTE_400_2`, 카카오 장애·오늘 한도 초과면 503 `ROUTE_503`입니다.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@GetMapping
	public ApiResponse<RoutesResponse> getRoutes(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "방향: PLACE(회사 → 장소) / HOME(장소 → 집)", example = "PLACE")
		@RequestParam RouteDirection to) {
		return ApiResponse.ok(routeService.getRoutes(userId, roomId, to));
	}
}
