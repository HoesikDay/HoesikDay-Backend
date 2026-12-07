package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.room.entity.RoomMember;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "투표 현황에 보이는 멤버 (날짜·장소 투표 공통)")
public record VoterResponse(
	@Schema(description = "참여 ID", example = "3")
	Long memberId,

	@Schema(description = "이름", example = "김팀장")
	String name,

	@Schema(description = "필수 멤버인지", example = "true")
	boolean required,

	@Schema(description = "나인지", example = "false")
	boolean me
) {

	public static VoterResponse of(RoomMember member, Long myMemberId) {
		return new VoterResponse(member.getId(), member.getUser().getName(), member.isRequired(),
			member.getId().equals(myMemberId));
	}
}
