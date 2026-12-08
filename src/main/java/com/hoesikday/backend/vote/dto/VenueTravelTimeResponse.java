package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 장소 후보 하나의 이동 시간 (지하철 역 사이 시간만, 도보·배차 간격 제외한 추정치). 분은 반올림한 정수다.
 */
@Schema(description = "장소 후보 하나의 이동 시간 (역 사이 지하철 시간 추정치, 분 단위 반올림)")
public record VenueTravelTimeResponse(

	@Schema(description = "장소 후보 ID (장소 후보 목록의 candidateId)", example = "31")
	Long candidateId,

	@Schema(description = "회사에서: 회식 회사 위치의 가까운 역 → 장소 역. 회사 위치가 없거나, 근처에 역이 없거나, "
		+ "지하철로 이어지지 않으면 null", example = "11", nullable = true)
	Integer fromOfficeMinutes,

	@Schema(description = "내 귀가: 장소 역 → 내 집 역. 집 정보가 없거나 근처에 역이 없으면 null", example = "25",
		nullable = true)
	Integer myCommuteMinutes,

	@Schema(description = "귀가 평균: 귀가 시간을 계산할 수 있는 참석자들의 평균. 한 명도 없으면 null", example = "55",
		nullable = true)
	Integer averageCommuteMinutes,

	@Schema(description = "최장: 귀가 시간이 가장 긴 참석자의 시간. 한 명도 없으면 null", example = "92", nullable = true)
	Integer longestCommuteMinutes,

	@Schema(description = "귀가 평균·최장에 들어간 참석자 수 (집 정보가 없는 사람, 불참자는 빠진다)", example = "5")
	int commuteMemberCount
) {
}
