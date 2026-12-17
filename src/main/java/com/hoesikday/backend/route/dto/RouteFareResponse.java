package com.hoesikday.backend.route.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 요금. 하나로 정해지면 min = max, 같은 구간에 탈 수 있는 버스가 여러 대라 요금이 갈리면 범위다 */
@Schema(description = "요금 (원). 하나로 정해지면 min과 max가 같다")
public record RouteFareResponse(

	@Schema(description = "최소 요금 (원)", example = "1650")
	int min,

	@Schema(description = "최대 요금 (원)", example = "3200")
	int max
) {
}
