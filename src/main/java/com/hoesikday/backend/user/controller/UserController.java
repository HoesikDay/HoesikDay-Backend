package com.hoesikday.backend.user.controller;

import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "사용자", description = "기기 토큰으로 식별하는 사용자와 내 정보")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
public class UserController {

	private final UserService userService;

	@Operation(
		summary = "사용자 생성 (기기 토큰 발급)",
		description = """
			회원가입 없이 새 사용자를 만들고 이 기기의 토큰을 발급합니다. 로그인 없이 호출할 수 있습니다.

			- 응답의 `token`은 이때 한 번만 내려줍니다. 브라우저에 저장해 두고 이후 요청마다
			  `Authorization: Bearer <토큰>` 헤더로 보냅니다.
			- 새 사용자의 기본값: 음주 여부 `true`(마셔요), 못 먹는 음식 없음, 집 근처역 없음.
			- 토큰을 잃어버리면(브라우저 저장소 삭제, 다른 기기) 같은 사용자로 돌아갈 방법이 없습니다.
			""")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CreateUserResponse> create(
		@Valid @RequestBody CreateUserRequest request,
		@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
		return ApiResponse.ok(userService.create(request.name(), userAgent));
	}
}
