package com.hoesikday.backend.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "사용자 생성 결과")
public record CreateUserResponse(
	@Schema(description = "사용자 ID", example = "1")
	Long userId,

	@Schema(description = """
		기기 토큰 원문. 이 응답에서 한 번만 내려주며 서버는 다시 알려줄 수 없다.
		브라우저에 저장해 두고 이후 요청마다 Authorization: Bearer <토큰> 헤더로 보낸다.""",
		example = "q3Zt8w0mJ2H6lQ1yQkR9cX4bVfN7aLp0sUeT5gYhW2E")
	String token
) {
}
