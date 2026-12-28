package com.hoesikday.backend.transit.dto;

import com.hoesikday.backend.transit.entity.SubwayStation;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "가까운 역")
public record StationSummaryResponse(
	@Schema(description = "대표 역 ID (역 검색의 stationId와 동일)", example = "21")
	Long stationId,

	@Schema(description = "역 이름 (\"역\"을 뺀 이름)", example = "역삼")
	String name
) {

	public static StationSummaryResponse of(SubwayStation station) {
		return station == null ? null : new StationSummaryResponse(station.getId(), station.getName());
	}
}
