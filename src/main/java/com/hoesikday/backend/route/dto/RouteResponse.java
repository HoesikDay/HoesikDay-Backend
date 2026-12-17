package com.hoesikday.backend.route.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 경로 하나 (가는 길 화면의 경로 카드 한 장) */
@Schema(description = "경로 하나")
public record RouteResponse(

	@Schema(description = "경로 종류 (버스 / 지하철 / 버스+지하철 탭)", example = "SUBWAY")
	RouteType type,

	@Schema(description = "총 걸리는 시간 (분, 출발지·도착지까지 걷는 시간 포함, 기다리는 시간 제외)", example = "19")
	int minutes,

	@Schema(description = "총 거리 (m)", example = "11141")
	int distanceMeters,

	@Schema(description = "환승 횟수", example = "1")
	int transfers,

	@Schema(description = "요금. 카카오가 요금을 주지 않으면 null", nullable = true)
	RouteFareResponse fare,

	@Schema(description = "구간 (걷기·지하철·버스, 가는 순서대로)")
	List<RouteLegResponse> legs
) {
}
