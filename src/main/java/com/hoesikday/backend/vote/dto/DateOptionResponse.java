package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.vote.entity.VoteAnswer;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** 날짜 후보 하나의 투표 현황. 집계에는 지금 참석 중인 멤버의 응답만 센다 (불참 멤버의 응답은 보관만 한다) */
@Schema(description = "날짜 후보 하나와 투표 현황")
public record DateOptionResponse(
	@Schema(description = "날짜 후보 ID", example = "7")
	Long dateOptionId,

	@Schema(description = "날짜", example = "2026-12-18")
	LocalDate date,

	@Schema(description = "확정된 날짜인지 (확정된 날짜는 삭제할 수 없다)", example = "false")
	boolean confirmed,

	@Schema(description = "돼요 인원", example = "4")
	int yesCount,

	@Schema(description = "애매해요 인원", example = "1")
	int maybeCount,

	@Schema(description = "안 돼요 인원", example = "1")
	int noCount,

	@Schema(description = "아직 응답하지 않은 인원 (참석 중인 멤버 기준)", example = "0")
	int noResponseCount,

	@Schema(description = "돼요를 누른 멤버")
	List<VoterResponse> yesMembers,

	@Schema(description = "애매해요를 누른 멤버. 익명 회식이면 빈 목록 (인원은 maybeCount로 본다)")
	List<VoterResponse> maybeMembers,

	@Schema(description = "안 돼요를 누른 멤버. 익명 회식이면 필수 멤버만 들어 있다 (인원은 noCount로 본다)")
	List<VoterResponse> noMembers,

	@Schema(description = "필수 멤버 중 안 돼요를 누른 사람이 있는지 (익명이어도 표시)", example = "false")
	boolean requiredMemberUnavailable,

	@Schema(description = "내 응답. 아직 응답하지 않았으면 null", example = "YES", nullable = true)
	VoteAnswer myAnswer
) {
}
