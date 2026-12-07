package com.hoesikday.backend.room.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.service.RoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
}
