package com.hoesikday.backend.address.dto;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "고른 주소의 가장 가까운 역 (저장 전 미리보기)")
public record NearestStationResponse(
	@Schema(description = "가장 가까운 역 (같은 이름·지역의 역은 한 묶음), 10km 안에 없으면 null",
		nullable = true)
	StationSearchResponse station
) {
}
