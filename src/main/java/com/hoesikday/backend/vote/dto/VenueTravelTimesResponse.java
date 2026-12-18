package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "장소 후보별 이동 시간")
public record VenueTravelTimesResponse(

	@Schema(description = "이동 시간 출처. 모든 후보가 같은 출처다 (후보끼리 비교할 수 있게 섞지 않는다). "
		+ "ESTIMATE면 화면에 \"추정\"을 표시하세요", example = "KAKAO")
	TravelTimeSource source,

	@Schema(description = "후보별 이동 시간 (candidateId 순서). 장소 후보 목록과 candidateId로 합쳐서 보여준다")
	List<VenueTravelTimeResponse> candidates
) {
}
