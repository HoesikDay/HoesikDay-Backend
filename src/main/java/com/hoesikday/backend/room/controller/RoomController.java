package com.hoesikday.backend.room.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.room.dto.ChangeRequiredRequest;
import com.hoesikday.backend.room.dto.ConfirmRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.InvitePreviewResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.dto.JoinRoomResponse;
import com.hoesikday.backend.room.dto.MyRoomResponse;
import com.hoesikday.backend.room.dto.RoomDetailResponse;
import com.hoesikday.backend.room.dto.RoomListFilter;
import com.hoesikday.backend.room.dto.UpdateMyMembershipRequest;
import com.hoesikday.backend.room.dto.UpdateRoomRequest;
import com.hoesikday.backend.room.service.RoomConfirmationService;
import com.hoesikday.backend.room.service.RoomQueryService;
import com.hoesikday.backend.room.service.RoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회식", description = "회식 만들기·초대·참여, 회식 목록·상세, 회식방 안에서 바꾸기·나가기·삭제, 확정·확정 취소")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms")
public class RoomController {

	private final RoomService roomService;
	private final RoomQueryService roomQueryService;
	private final RoomConfirmationService roomConfirmationService;

	@Operation(
		summary = "내 회식 목록",
		description = """
			- 지금 참여 중인 회식만 조회 (나간 회식, 삭제한 회식 제외)
			- `filter`: `ALL`(전체, 기본) / `HOSTED`(내가 만든) / `INVITED`(초대받은)
			- `progress`: `PLANNING`(진행 중) / `CONFIRMED`(확정, 당일 포함) / `DONE`(완료, 확정 날짜가 지남), 한국 시간 기준
			- 순서: 진행 중(최근 참여순) → 확정(가까운 날짜순) → 완료(최근 날짜순)
			- `officeArea`: 내가 이 회식에 설정한 회사 기준, 사람마다 다를 수 있음
			""")
	@GetMapping
	public ApiResponse<List<MyRoomResponse>> getMyRooms(@CurrentUser Long userId,
		@Parameter(description = "목록 탭", example = "ALL") @RequestParam(defaultValue = "ALL") RoomListFilter filter) {
		return ApiResponse.ok(roomQueryService.getMyRooms(userId, filter));
	}

	@Operation(
		summary = "회식 상세",
		description = """
			- 참여자만 가능
			- `members`: 모든 참여자에게 같은 목록, 방장 먼저 그다음 참여한 순서, 집과 회사는 미포함
			- `me`: 요청한 본인의 정보, 집은 여기에만 포함
			- 술 여부와 회사는 이 회식의 값, 못 먹는 음식과 집은 내 정보 값

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@GetMapping("/{roomId}")
	public ApiResponse<RoomDetailResponse> getRoom(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "회식 만들기",
		description = """
			- 만든 사람이 방장으로 참여, 응답의 `code`로 초대 링크 생성
			- 처음 쓰는 방장은 `POST /api/users`로 토큰을 받은 뒤 호출
			- 회사 주소는 주소 검색 결과의 `roadAddress`와 `addressKey`를 함께 전송, 내 정보 회사가 비어 있으면 내 정보에도 저장
			- `drinks`: 이 회식에만 저장, 보내지 않으면 내 정보의 음주 여부 사용
			- 1인당 예산은 공식 회식만 저장, 번개 회식이면 무시
			- 날짜, 장소 후보는 회식 생성 후 각 후보 추가 API로 전송

			**오류**
			- 400 `ADDRESS_400_1`: `roadAddress`와 `addressKey` 중 하나만 전송
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CreateRoomResponse> create(@CurrentUser Long userId,
		@Valid @RequestBody CreateRoomRequest request) {
		return ApiResponse.ok(roomService.create(userId, request));
	}

	@Operation(
		summary = "회식 설정 변경 (방장)",
		description = """
			- 방장만 가능, 보낸 항목만 변경 (예: `{"startTime":"19:30"}`)
			- 1인 예산은 `null`을 보내면 삭제, 이름과 회사 주소는 삭제 불가
			- `anonymous`: 날짜 투표에서 애매해요, 안 돼요 이름 숨김 (필수 멤버의 안 돼요는 표시)
			- 1인 예산과 `anonymous`는 공식 회식만 저장, 번개 회식이면 무시
			- 회사는 `officeRoadAddress`와 `officeAddressKey`를 함께 전송, 이미 참여한 멤버(방장 포함)의 회사는 유지
			- 응답은 바뀐 회식 상세

			**오류**
			- 400 `ADDRESS_400_1`: 도로명 주소와 주소 식별값 중 하나만 전송
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 403 `ROOM_403_2`: 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@PatchMapping("/{roomId}")
	public ApiResponse<RoomDetailResponse> update(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Valid @RequestBody UpdateRoomRequest request) {
		roomService.update(userId, roomId, request);
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "이 회식의 내 정보 변경 (회사·술·참석)",
		description = """
			- 보낸 항목만 변경 (예: `{"drinks":false}`), 방장도 사용 가능
			- 이 회식에만 저장, 내 정보(`GET /api/users/me`)는 유지
			- `attending`: 갑자기 못 가게 되면 `false`(불참), 날짜 투표와는 별개의 값
			- 집과 못 먹는 음식은 `PATCH /api/users/me`로 변경
			- 회사는 `officeRoadAddress`와 `officeAddressKey`를 함께 전송, 삭제 불가
			- 응답은 바뀐 회식 상세

			**오류**
			- 400 `ADDRESS_400_1`: 도로명 주소와 주소 식별값 중 하나만 전송
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@PatchMapping("/{roomId}/members/me")
	public ApiResponse<RoomDetailResponse> updateMyMembership(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Valid @RequestBody UpdateMyMembershipRequest request) {
		roomService.updateMyMembership(userId, roomId, request);
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "필수 멤버 지정/해제 (방장)",
		description = """
			- 방장만 가능, 공식 회식 전용
			- `memberId`는 회식 상세의 `members[].memberId`
			- 응답은 바뀐 회식 상세

			**오류**
			- 400 `ROOM_400_1`: 번개 회식
			- 403 `ROOM_403_2`: 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `ROOM_404_1`: 이 회식의 멤버가 아님 (나간 멤버 포함)
			""")
	@PatchMapping("/{roomId}/members/{memberId}/required")
	public ApiResponse<RoomDetailResponse> changeRequired(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "멤버(참여) ID", example = "3") @PathVariable Long memberId,
		@Valid @RequestBody ChangeRequiredRequest request) {
		roomService.changeRequired(userId, roomId, memberId, request.required());
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "회식 확정 (방장)",
		description = """
			- 방장만 가능 (공식, 번개 모두), 날짜 후보와 장소 후보를 하나씩 함께 전송
			- 이미 확정된 회식이면 새 날짜, 장소로 변경 (지난 회식은 변경 불가)
			- 필수 멤버가 안 되는 날이나 표가 적은 장소도 확정 가능, 오늘 날짜도 가능
			- 확정된 동안 후보 추가, 삭제와 투표는 409 `VOTE_409_6`
			- 응답은 바뀐 회식 상세

			**오류**
			- 400 `COMMON_400`: 날짜와 장소 중 하나만 전송
			- 400 `ROOM_400_2`: 지난 날짜 (한국 시간 기준)
			- 403 `ROOM_403_2`: 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_1`, `VOTE_404_2`: 이 회식의 날짜, 장소 후보가 아님 (삭제된 후보 포함)
			- 409 `ROOM_409_1`: 이미 확정된 날짜가 지난 회식 (한국 시간 기준)
			""")
	@PutMapping("/{roomId}/confirmation")
	public ApiResponse<RoomDetailResponse> confirm(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Valid @RequestBody ConfirmRoomRequest request) {
		roomConfirmationService.confirm(userId, roomId, request.dateOptionId(), request.venueCandidateId());
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "회식 확정 취소 (방장)",
		description = """
			- 방장만 가능, 회식 당일까지 취소 가능
			- 후보 추가, 삭제와 투표가 다시 열리고 기존 투표는 유지
			- 확정 전에 호출해도 성공
			- 응답은 바뀐 회식 상세

			**오류**
			- 403 `ROOM_403_2`: 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 409 `ROOM_409_1`: 확정 날짜가 지난 회식 (한국 시간 기준)
			""")
	@DeleteMapping("/{roomId}/confirmation")
	public ApiResponse<RoomDetailResponse> cancelConfirmation(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		roomConfirmationService.cancel(userId, roomId);
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "회식 삭제 (방장)",
		description = """
			- 방장만 가능, 완료된 회식도 삭제 가능
			- 모든 멤버의 목록에서 제외, 회식 상세와 초대 링크는 404 `ROOM_404`

			**오류**
			- 403 `ROOM_403_2`: 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님, 이미 삭제한 회식 포함
			""")
	@DeleteMapping("/{roomId}")
	public ApiResponse<Void> delete(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		roomService.delete(userId, roomId);
		return ApiResponse.ok();
	}

	@Operation(
		summary = "회식방 나가기",
		description = """
			- 방장은 나가기 불가, 회식 삭제 사용
			- 내 날짜, 장소 투표는 삭제, 내가 추가한 후보는 유지
			- 같은 초대 링크로 다시 참여 가능, 투표와 회사, 술 여부는 새로 입력

			**오류**
			- 403 `ROOM_403_1`: 방장의 나가기
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@DeleteMapping("/{roomId}/members/me")
	public ApiResponse<Void> leave(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		roomService.leave(userId, roomId);
		return ApiResponse.ok();
	}

	@Operation(
		summary = "초대 미리보기",
		description = """
			- 참여 전에 보는 회식 정보, 토큰 불필요
			- 확정 전: 날짜, 장소 후보 포함, 확정된 날짜와 장소는 `null`
			- 확정 후: 후보는 빈 목록
			- 멤버 목록, 표 수, 투표자, 후보를 올린 사람은 미포함
			- `hostOfficeRoadAddress`, `hostOfficeAddressKey`: 처음 쓰는 사람의 회사 기본값
			- 토큰을 보내면 `alreadyJoined`와 `roomId`(참여 중일 때) 포함, 토큰이 없으면 둘 다 `null`

			**오류**
			- 404 `ROOM_404`: 없는 코드이거나 삭제한 회식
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
			- 처음 쓰는 사람은 `POST /api/users`로 토큰을 받은 뒤 호출
			- 회사(`officeRoadAddress` + `officeAddressKey`)와 `drinks`는 이 회식에만 저장, 내 정보 회사가 비어 있으면 내 정보에도 저장
			- `drinks`를 보내지 않으면 내 정보의 음주 여부 사용
			- 이름, 집, 못 먹는 음식을 바꿨으면 먼저 `PATCH /api/users/me`로 저장
			- 나갔던 회식이면 이번에 보낸 회사, 술 여부로 다시 참여

			**오류**
			- 400 `ADDRESS_400_1`: 도로명 주소와 주소 식별값 중 하나만 전송
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 404 `ROOM_404`: 없는 코드이거나 삭제한 회식
			- 409 `ROOM_409`: 이미 참여 중
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@PostMapping("/invite/{code}/members")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<JoinRoomResponse> join(@CurrentUser Long userId,
		@Parameter(description = "초대 코드", example = "K7MP3QXA") @PathVariable String code,
		@Valid @RequestBody JoinRoomRequest request) {
		return ApiResponse.ok(roomService.join(userId, code, request));
	}
}
