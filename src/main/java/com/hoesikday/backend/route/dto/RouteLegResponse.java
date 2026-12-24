package com.hoesikday.backend.route.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "경로 한 구간 (걷기(WALK)는 노선·정거장 항목이 null)")
public record RouteLegResponse(

	@Schema(description = "구간 종류", example = "SUBWAY")
	RouteLegKind kind,

	@Schema(description = "걸리는 시간 (분), 구간의 합은 경로의 minutes와 동일", example = "13")
	int minutes,

	@Schema(description = "거리 (m), 출발·도착 도보 구간은 직선거리", example = "10100")
	int distanceMeters,

	@Schema(description = "노선 이름 (지하철 9호선, 버스 4312 등)", example = "9호선", nullable = true)
	String lineName,

	@Schema(description = "노선 종류 (지하철 일반·급행, 버스 간선·지선·마을·광역·직행·심야 등)",
		example = "급행", nullable = true)
	String lineType,

	@Schema(description = "같은 구간에 탈 수 있는 다른 노선 수 (\"147 외 2대\"의 2). 없으면 0", example = "0")
	int otherLineCount,

	@Schema(description = "타는 역·정류장", example = "신논현", nullable = true)
	String boardStop,

	@Schema(description = "내리는 역·정류장", example = "여의도", nullable = true)
	String alightStop,

	@Schema(description = "타고 가는 역·정류장 수 (탄 곳 제외)", example = "4", nullable = true)
	Integer stopCount
) {
}
