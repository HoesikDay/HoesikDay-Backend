package com.hoesikday.backend.area.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "추천 동네 (\"여기서 모이면 공평해요\")")
public record AreasResponse(
	@Schema(description = """
		귀가 평균에 들어간 인원 (지금 참석 중이고 집 정보가 있는 멤버). 0이면 계산할 수 없어 areas가 비어 있다""",
		example = "5")
	int commuteMemberCount,

	@Schema(description = "추천 동네, 공평한 순 (귀가 평균 짧은 순 → 최장 짧은 순). 최대 5곳")
	List<AreaResponse> areas
) {

	public static AreasResponse empty() {
		return new AreasResponse(0, List.of());
	}
}
