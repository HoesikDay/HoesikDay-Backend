package com.hoesikday.backend.area.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "추천 동네 한 곳 (지하철역 묶음)")
public record AreaResponse(
	@Schema(description = "대표 역 ID (역 검색의 stationId와 같다). 동네 음식점 목록에 쓴다", example = "21")
	Long stationId,

	@Schema(description = "역 이름. 화면에서 동네 이름으로 보여준다", example = "역삼")
	String name,

	@Schema(description = "내 출발 회사(이 회식에서 고른 회사, 좌표가 없으면 회식 회사)의 가까운 역에서 이 역까지 (분, 반올림). "
		+ "회사 좌표나 가까운 역이 없거나 지하철로 이어지지 않으면 null",
		example = "11", nullable = true)
	Integer fromOfficeMinutes,

	@Schema(description = "이 역에서 참석자 집 역까지 시간의 평균 (분, 반올림)", example = "55")
	int averageCommuteMinutes,

	@Schema(description = "이 역에서 참석자 집 역까지 가장 오래 걸리는 시간 (분, 반올림)", example = "92")
	int longestCommuteMinutes
) {
}
