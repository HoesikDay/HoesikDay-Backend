package com.hoesikday.backend.room.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.InvitePreviewResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.JoinRoomResponse;
import com.hoesikday.backend.room.service.RoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회식", description = "회식 만들기·초대·참여")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms")
public class RoomController {

	private final RoomService roomService;

	@Operation(
		summary = "회식 만들기",
		description = """
			회식을 만들고 만든 사람을 방장으로 참여시킵니다. 응답의 `code`로 초대 링크를 만듭니다.

			- 처음 쓰는 방장은 토큰이 없으므로, 참여 정보(이름·집·취향)까지 입력받은 뒤
			  `POST /api/users`로 토큰을 받고 이 API를 호출합니다.
			- 회사 주소는 방장의 이 회식 회사가 됩니다. 내 정보 회사가 비어 있으면 내 정보에도 저장합니다.
			- 술 여부(`drinks`)는 이 회식에만 저장합니다. 보내지 않으면 내 정보의 음주 여부를 씁니다. 내 정보는 바꾸지 않습니다.
			- 1인당 예산은 공식 회식만 저장합니다. 번개 회식이면 보내도 무시합니다.
			- 날짜·장소 후보는 아직 받지 않습니다 (날짜·장소 API에서 추가 예정).
			""")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CreateRoomResponse> create(@CurrentUser Long userId,
		@Valid @RequestBody CreateRoomRequest request) {
		return ApiResponse.ok(roomService.create(userId, request));
	}

	@Operation(
		summary = "초대 미리보기",
		description = """
			초대 링크로 들어온 사람이 참여하기 전에 보는 회식 정보입니다. **토큰 없이** 호출할 수 있습니다.

			- 회식 이름·종류, 방장 이름, 방장 회사(도로명 주소와 `서울 강남구` 같은 짧은 지역 이름), 시간, 참여 인원,
			  확정된 날짜·장소를 돌려줍니다. 확정 전이면 날짜·장소는 `null`입니다.
			- **멤버 목록은 넣지 않습니다.** 참여한 뒤 회식 상세에서 봅니다.
			- 처음 쓰는 사람의 회사 단계는 `hostOfficeRoadAddress`를 기본값으로 채웁니다.
			  기존 사용자는 내 정보 회사를 기본값으로 쓰고, 두 주소(전체 도로명 주소)가 같은지 비교해
			  "초대한 사람과 같은/다른 회사예요"를 보여줍니다.
			- 토큰을 같이 보내면 `alreadyJoined`(이미 참여했는지)를 알려주고, 참여 중이면 `roomId`도 줍니다.
			  이때는 참여 화면을 건너뛰고 회식방으로 보내면 됩니다. 토큰이 없으면 둘 다 `null`입니다.
			- 없는 코드이거나 삭제한 회식이면 404 `ROOM_404`입니다.
			""")
	@GetMapping("/invite/{code}")
	public ApiResponse<InvitePreviewResponse> preview(
		@Parameter(description = "초대 코드", example = "K7MP3QXA") @PathVariable String code,
		@CurrentUser(required = false) Long userId) {
		return ApiResponse.ok(roomService.preview(code, userId));
	}

	@Operation(
		summary = "초대 링크로 회식 참여",
		description = """
			초대 코드로 회식에 참여합니다. 토큰이 필요합니다.

			- 처음 쓰는 사람은 참여 정보(이름·회사·집·취향)를 다 입력받은 뒤 `POST /api/users`로 토큰을 받고 이 API를 호출합니다.
			- 회사(`officeRoadAddress`)와 술 여부(`drinks`)는 **이 회식에만** 저장합니다.
			  화면에서 미리 채운 회사(처음 쓰는 사람은 방장 회사, 기존 사용자는 내 정보 회사)든 바꾼 회사든 고른 값을 보냅니다.
			- 내 정보 회사가 비어 있으면 이 회사로 채웁니다. 이미 있으면 내 정보는 바꾸지 않습니다.
			- 술 여부를 보내지 않으면 내 정보의 음주 여부를 씁니다. 내 정보의 음주 여부는 바꾸지 않습니다.
			- 이름·집·못 먹는 음식을 바꿨다면 이 API 전에 `PATCH /api/users/me`로 저장합니다 (모든 회식에 같이 쓰는 값).
			- 이미 참여 중이면 409 `ROOM_409`, 없는 코드이거나 삭제한 회식이면 404 `ROOM_404`입니다.
			- 나갔던 회식이면 다시 참여합니다. 회사·술 여부는 이번에 보낸 값으로 바뀝니다.
			""")
	@PostMapping("/invite/{code}/members")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<JoinRoomResponse> join(@CurrentUser Long userId,
		@Parameter(description = "초대 코드", example = "K7MP3QXA") @PathVariable String code,
		@Valid @RequestBody JoinRoomRequest request) {
		return ApiResponse.ok(roomService.join(userId, code, request));
	}
}
