package com.hoesikday.backend.transit.dto;

import com.hoesikday.backend.transit.entity.SubwayStation;
import io.swagger.v3.oas.annotations.media.Schema;

/** 가게의 가까운 역처럼 이름만 보여주는 역 (화면: "역삼역") */
@Schema(description = "가까운 역")
public record StationSummaryResponse(
	@Schema(description = "대표 역 ID (역 검색의 stationId와 같다)", example = "21")
	Long stationId,

	@Schema(description = "역 이름. 화면에서 \"역\"을 붙여 보여준다", example = "역삼")
	String name
) {

	/** station이 null이면 null */
	public static StationSummaryResponse of(SubwayStation station) {
		return station == null ? null : new StationSummaryResponse(station.getId(), station.getName());
	}
}
