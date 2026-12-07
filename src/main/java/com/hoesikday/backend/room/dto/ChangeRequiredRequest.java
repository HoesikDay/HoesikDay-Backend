package com.hoesikday.backend.room.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "필수 멤버 지정/해제 요청")
public record ChangeRequiredRequest(
	@Schema(description = "필수 멤버로 지정하면 true, 해제하면 false", example = "true")
	@NotNull(message = "필수 여부를 보내세요.")
	Boolean required
) {
}
