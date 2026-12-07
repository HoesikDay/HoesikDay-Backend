package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.vote.entity.VoteAnswer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "날짜 투표 요청")
public record VoteRequest(
	@Schema(description = "응답: YES(돼요) / MAYBE(애매해요) / NO(안 돼요)", example = "YES")
	@NotNull(message = "응답을 보내세요.")
	VoteAnswer answer
) {
}
