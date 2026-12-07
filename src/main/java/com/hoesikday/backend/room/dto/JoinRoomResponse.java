package com.hoesikday.backend.room.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "회식 참여 결과")
public record JoinRoomResponse(
	@Schema(description = "회식 ID (참여 후 회식 API에 쓴다)", example = "12")
	Long roomId
) {
}
