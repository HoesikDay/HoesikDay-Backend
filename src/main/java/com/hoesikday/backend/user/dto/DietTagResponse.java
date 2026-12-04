package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.user.entity.DietTag;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "못 먹는 음식")
public record DietTagResponse(
	@Schema(description = "코드 (수정 요청에 이 값을 보낸다)", example = "SEAFOOD")
	DietTag code,
	@Schema(description = "화면 표시 이름", example = "해산물")
	String label
) {

	public static DietTagResponse of(DietTag tag) {
		return new DietTagResponse(tag, tag.getLabel());
	}
}
