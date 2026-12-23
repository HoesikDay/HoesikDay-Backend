package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "장소 후보 하나의 이동 시간 (분 단위 반올림, 계산 방법은 source)과 내 막차")
public record VenueTravelTimeResponse(

	@Schema(description = "장소 후보 ID (장소 후보 목록의 candidateId)", example = "31")
	Long candidateId,

	@Schema(description = "내 출발 회사 → 장소. 회사 위치를 모르거나 경로가 없으면 null", example = "11", nullable = true)
	Integer fromOfficeMinutes,

	@Schema(description = "내 귀가: 장소 → 내 집. 집 정보가 없거나 경로가 없으면 null", example = "25",
		nullable = true)
	Integer myCommuteMinutes,

	@Schema(description = "귀가 평균: 귀가 시간을 계산할 수 있는 참석자들의 평균. 한 명도 없으면 null", example = "55",
		nullable = true)
	Integer averageCommuteMinutes,

	@Schema(description = "최장: 귀가 시간이 가장 긴 참석자의 시간. 한 명도 없으면 null", example = "92", nullable = true)
	Integer longestCommuteMinutes,

	@Schema(description = "귀가 평균·최장에 포함된 참석자 수 (집 정보가 없는 사람, 불참자 제외)", example = "5")
	int commuteMemberCount,

	@Schema(description = "장소 역에서 내 집 역까지 갈 수 있는 막차 출발 시각 (HH:mm), 없거나 알 수 없으면 null",
		example = "23:42", nullable = true)
	String myLastTrain
) {
}
