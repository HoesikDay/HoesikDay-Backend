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
			회원가입 없이 새 사용자를 내 정보와 함께 만들고 이 기기의 토큰을 발급합니다. 로그인 없이 호출할 수 있습니다.
			처음 내 정보를 저장할 때(회식 참여 정보 입력을 마칠 때 등) 한 번 호출합니다. 이후에는 내 정보 수정을 씁니다.

			- 응답의 `token`은 이때 한 번만 내려줍니다. 브라우저에 저장해 두고 이후 요청마다
			  `Authorization: Bearer <토큰>` 헤더로 보냅니다.
			- 이름만 필수입니다. 빠진 항목은 기본값: 음주 여부 `true`(마셔요), 못 먹는 음식 없음, 집 없음, 회사 없음.
			- 집은 근처역(`homeStationId`)과 주소(`homeRoadAddress` + `homeAddressKey`) 중 하나만 보냅니다. 둘 다 보내면 400 `USER_400_1`입니다.
			- 주소는 주소 검색(`GET /api/addresses`) 결과의 `roadAddress`와 `addressKey`를 함께 보냅니다. 서버가 `addressKey`로 좌표를 조회해 저장합니다
			  (하나만 보내면 400 `ADDRESS_400_1`, 좌표가 없는 주소면 400 `ADDRESS_400_2`, 좌표 조회 장애면 503 `ADDRESS_503_2`이고 저장하지 않습니다).
			- 없는 역이면 404 `TRANSIT_404_1`이고 사용자를 만들지 않습니다.
			- 회사 주소는 보통 처음 회식을 만들거나 참여할 때 채워집니다.
			- 토큰을 잃어버리면(브라우저 저장소 삭제, 다른 기기) 같은 사용자로 돌아갈 방법이 없습니다.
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
			이름, 집(근처역 또는 주소), 못 먹는 음식, 음주 여부, 회사 주소를 돌려줍니다.

			- `homeType`이 `STA`면 `homeStation`(역 검색 결과와 같은 형식), `ADD`면 `homeRoadAddress`·`homeAddressKey`가 있습니다.
			  집을 정하지 않았으면 `STA`이고 모두 `null`입니다.
			- 집이 주소면 `homeNearestStation`에 가장 가까운 역(10km 안)을 줍니다. 저장하지 않고 조회할 때 계산합니다.
			- `officeAddressKey`는 회식 참여 화면이 내 회사를 미리 채울 때 `officeRoadAddress`와 함께 그대로 보냅니다.
			- 회사 주소는 처음 회식을 만들거나 참여할 때 채워지고, 이후에는 내 정보 수정에서만 바뀝니다. 아직 없으면 `null`입니다.
			- 회사와 음주 여부는 다음 회식에 미리 채우는 기본값입니다 (회식마다의 값은 회식 API에서 봅니다).
			""")
	@GetMapping("/me")
	public ApiResponse<MyInfoResponse> getMyInfo(@CurrentUser Long userId) {
		return ApiResponse.ok(userService.getMyInfo(userId));
	}

	@Operation(
		summary = "내 정보 수정",
		description = """
			보낸 항목만 바꾸고, 보내지 않은 항목은 그대로 둡니다. 화면에서 항목마다 고치므로 바꾼 항목만 보내면 됩니다.

			- 예) 술 여부만 바꾸기: `{"drinks": false}`
			- 집 근처역은 역 검색 결과의 `stationId`를 보냅니다. `null`을 보내면 지웁니다. 없는 역이면 404 `TRANSIT_404_1`입니다.
			  같은 이름·같은 지역의 다른 호선 ID를 보내도 역 검색의 `stationId`(대표 역)로 저장합니다.
			- 못 먹는 음식은 바꿀 때 전체 목록을 보냅니다. 빈 목록이면 모두 지웁니다. 모르는 코드는 400입니다.
			- 직접 입력은 `null`이나 빈 문자열을 보내면 지웁니다.
			- 이름은 지울 수 없습니다. 빈 이름은 400입니다.
			- 집 주소(`homeRoadAddress` + `homeAddressKey`)를 보내면 근처역을 지우고 주소로 바꿉니다. `homeStationId`와 함께 보내면 400 `USER_400_1`입니다.
			- 회사 주소(`officeRoadAddress` + `officeAddressKey`)는 지울 수 없습니다.
			- 주소는 주소 검색(`GET /api/addresses`) 결과의 `roadAddress`와 `addressKey`를 함께 보냅니다. 서버가 `addressKey`로 좌표를 조회해 저장합니다
			  (하나만 보내면 400 `ADDRESS_400_1`, 좌표가 없는 주소면 400 `ADDRESS_400_2`, 좌표 조회 장애면 503 `ADDRESS_503_2`이고 저장하지 않습니다).
			- 회사와 술 여부는 **다음 회식에 미리 채우는 기본값**입니다. 바꿔도 이미 참여한 회식의 회사·술 여부는 그대로입니다.
			  (회식마다의 회사·술 여부는 회식 참여와 회식 화면에서 따로 바꿉니다.)
			""")
	@PatchMapping("/me")
	public ApiResponse<MyInfoResponse> updateMyInfo(@CurrentUser Long userId,
		@Valid @RequestBody UpdateMyInfoRequest request) {
		return ApiResponse.ok(userService.updateMyInfo(userId, request));
	}
}
