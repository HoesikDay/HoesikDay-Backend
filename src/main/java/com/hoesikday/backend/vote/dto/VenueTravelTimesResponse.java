package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "장소 후보별 이동 시간")
public record VenueTravelTimesResponse(

	@Schema(description = "이동 시간 출처 (모든 후보 동일), ESTIMATE면 화면에 \"추정\" 표시 필요", example = "KAKAO")
	TravelTimeSource source,

	@Schema(description = "후보별 이동 시간 (candidateId 순서)")
	List<VenueTravelTimeResponse> candidates
) {
}
