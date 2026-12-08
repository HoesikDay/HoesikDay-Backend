package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "장소 후보별 이동 시간")
public record VenueTravelTimesResponse(

	@Schema(description = "후보별 이동 시간 (candidateId 순서). 장소 후보 목록과 candidateId로 합쳐서 보여준다")
	List<VenueTravelTimeResponse> candidates
) {
}
