package com.hoesikday.backend.room.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "회식 만들기 결과")
public record CreateRoomResponse(
	@Schema(description = "회식 ID", example = "1")
	Long roomId,

	@Schema(description = "초대 코드 (초대 링크용)", example = "K7MP3QXA")
	String code
) {
}
