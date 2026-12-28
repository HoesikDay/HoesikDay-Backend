package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "날짜 후보 목록과 투표 현황")
public record DateOptionsResponse(
	@Schema(description = "\"안 돼요\" 익명 여부, true면 애매해요·안 돼요 이름 숨김",
		example = "false")
	boolean anonymous,

	@Schema(description = "회식 확정 여부, true면 후보 추가·삭제와 투표 불가",
		example = "false")
	boolean roomConfirmed,

	@Schema(description = "내가 날짜 후보를 추가·삭제할 수 있는지 (공식 = 방장만, 번개 = 전원, 확정된 회식이면 false)",
		example = "true")
	boolean canManageOptions,

	@Schema(description = "내가 투표할 수 있는지 (불참이거나 확정된 회식이면 false)", example = "true")
	boolean canVote,

	@Schema(description = "투표 인원 = 지금 참석 중인 멤버 수 (불참 멤버 제외)", example = "6")
	int voterCount,

	@Schema(description = "날짜 후보. 돼요 많은 순 → 애매해요 적은 순 → 날짜 빠른 순")
	List<DateOptionResponse> options
) {
}
