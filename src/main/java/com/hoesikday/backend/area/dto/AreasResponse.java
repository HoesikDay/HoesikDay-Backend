package com.hoesikday.backend.area.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "추천 동네 (\"여기서 모이면 공평해요\")")
public record AreasResponse(
	@Schema(description = """
		귀가 평균에 포함된 인원 (지금 참석 중이고 집 정보가 있는 멤버), 0이면 areas는 빈 목록""",
		example = "5")
	int commuteMemberCount,

	@Schema(description = "추천 동네, 귀가 평균 → 최장 시간이 짧은 순, 최대 5곳")
	List<AreaResponse> areas
) {

	public static AreasResponse empty() {
		return new AreasResponse(0, List.of());
	}
}
