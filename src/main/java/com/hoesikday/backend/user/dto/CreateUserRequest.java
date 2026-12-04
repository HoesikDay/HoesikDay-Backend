package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "사용자 생성 요청")
public record CreateUserRequest(
	@Schema(description = "이름 (앞뒤 공백은 지운다)", example = "박대리", maxLength = User.NAME_MAX_LENGTH)
	@NotBlank(message = "이름을 입력하세요.")
	@Size(max = User.NAME_MAX_LENGTH, message = "이름은 " + User.NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	String name
) {
}
