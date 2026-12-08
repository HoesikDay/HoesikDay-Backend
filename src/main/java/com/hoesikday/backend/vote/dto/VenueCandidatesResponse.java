package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "장소 후보 목록과 투표 현황")
public record VenueCandidatesResponse(
	@Schema(description = "회식이 확정됐는지. 확정된 동안은 후보 추가·삭제와 투표를 할 수 없다 (방장이 확정을 취소하면 다시 열린다)",
		example = "false")
	boolean roomConfirmed,

	@Schema(description = "내가 장소 후보를 올릴 수 있는지 (공식 = 방장만, 번개 = 전원, 확정된 회식이면 false)",
		example = "true")
	boolean canAdd,

	@Schema(description = "내가 투표할 수 있는지 (불참이거나 확정된 회식이면 false)", example = "true")
	boolean canVote,

	@Schema(description = "투표 인원 = 지금 참석 중인 멤버 수 (불참 멤버 제외)", example = "6")
	int voterCount,

	@Schema(description = "장소 후보. 표 많은 순 → 먼저 올린 순")
	List<VenueCandidateResponse> candidates
) {
}
