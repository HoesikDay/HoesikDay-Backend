package com.hoesikday.backend.room.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "회식 확정 요청. 날짜 후보 하나와 장소 후보 하나를 함께 보낸다")
public record ConfirmRoomRequest(
	@Schema(description = "확정할 날짜 후보 ID", example = "7")
	@NotNull(message = "확정할 날짜 후보를 보내세요.")
	Long dateOptionId,

	@Schema(description = "확정할 장소 후보 ID", example = "5")
	@NotNull(message = "확정할 장소 후보를 보내세요.")
	Long venueCandidateId
) {
}
