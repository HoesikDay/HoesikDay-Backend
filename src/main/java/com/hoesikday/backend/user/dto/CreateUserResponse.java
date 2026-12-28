package com.hoesikday.backend.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "사용자 생성 결과")
public record CreateUserResponse(
	@Schema(description = "사용자 ID", example = "1")
	Long userId,

	@Schema(description = "기기 토큰 (재발급 불가)",
		example = "q3Zt8w0mJ2H6lQ1yQkR9cX4bVfN7aLp0sUeT5gYhW2E")
	String token
) {
}
