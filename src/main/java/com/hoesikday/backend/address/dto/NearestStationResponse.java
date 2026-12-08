package com.hoesikday.backend.address.dto;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "고른 주소의 가장 가까운 역 (저장 전 미리보기)")
public record NearestStationResponse(
	@Schema(description = "가장 가까운 역 묶음 (같은 이름·지역의 역을 하나로, 지나는 호선 포함). "
		+ "내 정보의 homeNearestStation과 같은 기준이다. 10km 안에 역이 없으면 null (수도권 밖 주소 등)",
		nullable = true)
	StationSearchResponse station
) {
}
