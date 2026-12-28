package com.hoesikday.backend.user.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.dto.MyInfoResponse;
import com.hoesikday.backend.user.dto.UpdateMyInfoRequest;
import com.hoesikday.backend.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
			- 이름만 필수
			- `token`은 재발급 불가, 브라우저에 저장 후 `Authorization: Bearer <토큰>`으로 전송
			- 집은 근처역(`homeStationId`)과 주소(`homeRoadAddress` + `homeAddressKey`) 중 하나만 전송
			- 주소는 주소 검색 결과의 `roadAddress`와 `addressKey`를 함께 전송

			**오류**
			- 400 `USER_400_1`: 근처역과 집 주소를 함께 전송
			- 400 `ADDRESS_400_1`: `roadAddress`와 `addressKey` 중 하나만 전송
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 404 `TRANSIT_404_1`: 없는 역
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CreateUserResponse> create(
		@Valid @RequestBody CreateUserRequest request,
		@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
		return ApiResponse.ok(userService.create(request, userAgent));
	}

	@Operation(
		summary = "내 정보 조회",
		description = """
			- 집: `homeType`이 `STA`면 `homeStation`, `ADD`면 `homeRoadAddress` (미설정 시 `STA`, 모두 `null`)
			- 회사, 음주 여부: 다음 회식에 미리 채우는 기본값
			""")
	@GetMapping("/me")
	public ApiResponse<MyInfoResponse> getMyInfo(@CurrentUser Long userId) {
		return ApiResponse.ok(userService.getMyInfo(userId));
	}

	@Operation(
		summary = "내 정보 수정",
		description = """
			- 보낸 항목만 변경
			- 회사, 음주 여부를 바꿔도 이미 참여한 회식의 값은 유지
			- 삭제: `homeStationId`, `dietNote`는 `null`, `dietTags`는 빈 목록 전송 (이름, 회사는 삭제 불가)
			- 집은 근처역과 주소 중 하나만 전송, 바꾸면 기존 값은 삭제
			- 주소는 주소 검색 결과의 `roadAddress`와 `addressKey`를 함께 전송

			**오류**
			- 400 `USER_400_1`: 근처역과 집 주소를 함께 전송
			- 400 `ADDRESS_400_1`: `roadAddress`와 `addressKey` 중 하나만 전송
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 404 `TRANSIT_404_1`: 없는 역
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@PatchMapping("/me")
	public ApiResponse<MyInfoResponse> updateMyInfo(@CurrentUser Long userId,
		@Valid @RequestBody UpdateMyInfoRequest request) {
		return ApiResponse.ok(userService.updateMyInfo(userId, request));
	}
}
