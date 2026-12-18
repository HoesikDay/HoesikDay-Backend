package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 장소 후보 하나의 이동 시간과 내 막차·택시비. 시간은 응답의 source에 따라 카카오 최단 경로 또는 우리 추정이다.
 * 분은 반올림한 정수다.
 */
@Schema(description = "장소 후보 하나의 이동 시간 (분 단위 반올림, 계산 방법은 source)과 내 막차·택시비")
public record VenueTravelTimeResponse(

	@Schema(description = "장소 후보 ID (장소 후보 목록의 candidateId)", example = "31")
	Long candidateId,

	@Schema(description = "회사에서: 내 출발 회사(이 회식에서 고른 회사, 좌표가 없으면 회식 회사) → 장소. "
		+ "회사 위치를 모르거나 경로가 없으면 (ESTIMATE면 근처에 역이 없거나 "
		+ "지하철로 이어지지 않아도) null", example = "11", nullable = true)
	Integer fromOfficeMinutes,

	@Schema(description = "내 귀가: 장소 → 내 집. 집 정보가 없거나 경로가 없으면 null", example = "25",
		nullable = true)
	Integer myCommuteMinutes,

	@Schema(description = "귀가 평균: 귀가 시간을 계산할 수 있는 참석자들의 평균. 한 명도 없으면 null", example = "55",
		nullable = true)
	Integer averageCommuteMinutes,

	@Schema(description = "최장: 귀가 시간이 가장 긴 참석자의 시간. 한 명도 없으면 null", example = "92", nullable = true)
	Integer longestCommuteMinutes,

	@Schema(description = "귀가 평균·최장에 들어간 참석자 수 (집 정보가 없는 사람, 불참자는 빠진다)", example = "5")
	int commuteMemberCount,

	@Schema(description = "내 막차: 장소 역에서 이 시각까지 지하철을 타면 그날 안에 내 집 역에 갈 수 있다 (HH:mm, 실제 열차 "
		+ "시각표로 환승까지 계산). 확정 날짜의 요일(토·일·공휴일은 휴일 시각표), 확정 전이면 평일 기준. "
		+ "집 정보가 없거나, 장소와 집이 같은 역이거나, 그날 안에 갈 수 없거나, 시각표가 없는 역이면 null",
		example = "23:42", nullable = true)
	String myLastTrain,

	@Schema(description = "내 택시비: 장소 → 내 집 예상 요금(원). 서울 중형택시 요금, 직선거리 × 1.3, 회식이 끝나는 "
		+ "시각 기준 심야 할증, 100원 단위. 집 정보가 없으면 null", example = "9800", nullable = true)
	Integer myTaxiFare
) {
}
