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
			홈의 "내 회식" 목록입니다. 지금 참여 중인 회식만 돌려줍니다 (나간 회식·삭제한 회식 제외).

			- `filter`: `ALL`(전체, 기본) / `HOSTED`(내가 만든) / `INVITED`(초대받은)
			- `progress`: `PLANNING`(진행 중, 미확정) / `CONFIRMED`(확정, 회식 날짜가 안 지남, 당일 포함) / `DONE`(완료, 확정 날짜가 지남).
			  날짜는 한국 시간 기준입니다.
			- 순서: 진행 중 → 확정 → 완료. 진행 중은 최근에 참여한 회식부터, 확정은 가까운 날짜부터, 완료는 최근 날짜부터입니다.
			  화면의 "진행 중 1 / 확정 1 / 완료 1" 묶음과 개수는 `progress`로 나눠 셉니다.
			- 두 번째 줄: 확정 전이면 "일정 조율 중 · {officeArea} 출발", 확정 후면 "{confirmedDate} {startTime} · {confirmedPlaceName}".
			  `officeArea`는 **내가** 이 회식에 설정한 회사 기준이라 같은 회식이라도 사람마다 다를 수 있습니다.
			""")
	@GetMapping
	public ApiResponse<List<MyRoomResponse>> getMyRooms(@CurrentUser Long userId,
		@Parameter(description = "목록 탭", example = "ALL") @RequestParam(defaultValue = "ALL") RoomListFilter filter) {
		return ApiResponse.ok(roomQueryService.getMyRooms(userId, filter));
	}

	@Operation(
		summary = "회식 상세",
		description = """
			회식방 화면의 회식 정보와 멤버 목록입니다. **지금 참여 중인 사람만** 볼 수 있습니다.

			- 참여자가 아니면(나간 사람 포함) 회식이 있어도 404 `ROOM_404`입니다. 회식 ID만으로 회식이 있는지 알 수 없게 합니다.
			- `members`: 모든 참여자가 같은 목록을 받습니다. 이름·방장·필수·참석·술·못 먹는 음식만 있고 **집과 회사는 없습니다.**
			  방장이 먼저, 그다음 참여한 순서입니다. `me: true`가 나입니다.
			- `me`: 하단 "내 정보" 영역입니다. **요청한 사람 본인의 집(근처역 또는 주소)**·이 회식의 회사·참석·술·못 먹는 음식입니다.
			  집은 여기에만 있으므로 "나만 보여요"로 표시합니다.
			- 술 여부와 회사는 이 회식의 값이고, 못 먹는 음식과 집은 내 정보 값입니다.
			""")
	@GetMapping("/{roomId}")
	public ApiResponse<RoomDetailResponse> getRoom(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(roomQueryService.getRoom(userId, roomId));
	}

	@Operation(
		summary = "회식 만들기",
		description = """
			회식을 만들고 만든 사람을 방장으로 참여시킵니다. 응답의 `code`로 초대 링크를 만듭니다.

			- 처음 쓰는 방장은 토큰이 없으므로, 참여 정보(이름·집·취향)까지 입력받은 뒤
			  `POST /api/users`로 토큰을 받고 이 API를 호출합니다.
			- 회사 주소는 방장의 이 회식 회사가 됩니다. 내 정보 회사가 비어 있으면 내 정보에도 저장합니다.
			- 주소는 주소 검색(`GET /api/addresses`) 결과의 `roadAddress`와 `addressKey`를 함께 보냅니다. 서버가 `addressKey`로 좌표를 조회해 저장합니다
			  (하나만 보내면 400 `ADDRESS_400_1`, 좌표가 없는 주소면 400 `ADDRESS_400_2`, 좌표 조회 장애면 503 `ADDRESS_503_2`이고 저장하지 않습니다).
			  내 정보 회사를 그대로 보내면(같은 `addressKey`) 저장된 좌표를 다시 씁니다.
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
		summary = "회식 설정 변경 (방장)",
		description = """
			회식 설정(11-01)에서 이름·회사 주소·시작 시간·소요 시간·1인 예산·"안 돼요" 익명을 바꿉니다. **방장만** 할 수 있습니다.

			- 보낸 항목만 바꾸고 보내지 않은 항목은 그대로 둡니다. 예) 시작 시간만: `{"startTime":"19:30"}`
			- 1인 예산은 `null`을 보내면 지웁니다. 번개 회식이면 보내도 저장하지 않습니다.
			- `anonymous`: "안 돼요" 익명 (공식 회식만, 기본 꺼짐). 켜면 날짜 투표에서 애매해요·안 돼요 이름을 숨깁니다
			  (필수 멤버의 안 돼요는 보입니다). 번개 회식이면 보내도 저장하지 않습니다.
			- 이름·회사 주소는 지울 수 없습니다. 빈 값은 400입니다.
			- 회사는 `officeRoadAddress`와 `officeAddressKey`를 함께 보냅니다. 좌표 조회 오류는 회식 만들기와 같습니다.
			- 회사 주소를 바꾸면 초대 미리보기의 방장 회사(처음 참여하는 사람의 기본값)가 바뀝니다.
			  **이미 참여한 멤버(방장 포함)의 회사는 그대로**입니다. 각자의 회사는 이 회식의 내 정보에서 바꿉니다.
			- 응답은 바뀐 회식 상세입니다 (`GET /api/rooms/{roomId}`와 같음).
			- 방장이 아니면 403 `ROOM_403_2`, 참여 중이 아니면 404 `ROOM_404`입니다.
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
			회식 상세 하단 "내 정보"에서 이 회식의 회사·술 여부·참석을 바꿉니다. 방장도 여기서 바꿉니다.

			- 보낸 항목만 바꿉니다. 예) 술 토글만: `{"drinks":false}`
			- **이 회식에만** 저장하고 내 정보(`GET /api/users/me`)는 바꾸지 않습니다.
			- 참석(`attending`)은 기본 `true`입니다. 갑작스러운 사정으로 회식에 못 가면 `false`로 바꾸고, 멤버 목록에 "불참"으로 보입니다.
			  날짜 투표의 돼요/애매해요/안 돼요와는 다른 값입니다.
			- 집과 못 먹는 음식은 모든 회식이 같이 쓰는 내 정보라 `PATCH /api/users/me`로 바꿉니다.
			- 회사 주소는 지울 수 없습니다. 빈 값은 400입니다. `officeRoadAddress`와 `officeAddressKey`를 함께 보내고,
			  좌표 조회 오류는 회식 만들기와 같습니다.
			- 응답은 바뀐 회식 상세입니다. 참여 중이 아니면 404 `ROOM_404`입니다.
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
			멤버 탭(06-01)의 "필수 지정"·"필수 해제"입니다. **방장만**, **공식 회식에서만** 할 수 있습니다.

			- `memberId`는 회식 상세 `members[].memberId`입니다.
			- 응답은 바뀐 회식 상세입니다.
			- 방장이 아니면 403 `ROOM_403_2`, 번개 회식이면 400 `ROOM_400_1`,
			  이 회식의 멤버가 아니면(나간 멤버 포함) 404 `ROOM_404_1`, 내가 참여 중이 아니면 404 `ROOM_404`입니다.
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
			확정 탭의 "확정하기" 시트(06-08)에서 날짜 후보 하나와 장소 후보 하나를 골라 회식을 확정합니다.
			**방장만** 할 수 있습니다 (공식·번개 모두).

			- 날짜와 장소를 함께 보냅니다. 하나만 보내면 400 `COMMON_400`입니다.
			- 이미 확정된 회식이면 새로 보낸 날짜·장소로 바꿉니다 (확정 일시도 새로 기록).
			- 필수 멤버가 안 되는 날, 표가 적은 장소도 확정할 수 있습니다. 시트에서 보여 주기만 합니다.
			- 지난 날짜(한국 날짜 기준 오늘 이전)는 400 `ROOM_400_2`입니다. 오늘은 확정할 수 있습니다.
			- 확정된 동안은 날짜·장소 후보 추가·삭제와 투표가 409 `VOTE_409_6`입니다.
			  날짜·장소 목록의 `roomConfirmed`가 true가 되고 `canManageOptions`·`canAdd`·`canVote`·`canDelete`가 false가 됩니다.
			- 확정하면 홈 목록·상세의 `progress`가 `CONFIRMED`(날짜가 지나면 `DONE`)가 됩니다.
			- 응답은 바뀐 회식 상세입니다 (`confirmedDate`·`confirmedPlaceName`·`confirmedDateOptionId`·`confirmedVenueCandidateId`·`confirmedAt`).
			- 이 회식의 날짜·장소 후보가 아니면(삭제된 후보 포함) 404 `VOTE_404_1`·`VOTE_404_2`입니다.
			- 방장이 아니면 403 `ROOM_403_2`, 참여 중이 아니면 404 `ROOM_404`입니다.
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
			확정 탭의 "확정 취소하기"입니다. **방장만** 할 수 있습니다.

			- 날짜·장소 후보 추가·삭제와 투표가 다시 열립니다. 그동안의 투표는 그대로 남습니다.
			- 홈 목록·상세의 `progress`가 `PLANNING`으로 돌아갑니다. 회식 날짜가 지난(완료) 회식도 취소할 수 있습니다.
			- 확정 전이어도 성공입니다 (같은 요청을 다시 보내도 결과가 같습니다).
			- 응답은 바뀐 회식 상세입니다.
			- 방장이 아니면 403 `ROOM_403_2`, 참여 중이 아니면 404 `ROOM_404`입니다.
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
			회식을 삭제합니다. **방장만** 할 수 있습니다.

			- 모든 멤버의 목록에서 사라지고, 회식 상세와 초대 링크는 404 `ROOM_404`가 됩니다 (12-01 "없는 회식").
			- 정산 기능이 보류라 지금은 완료된 회식도 제한 없이 삭제할 수 있습니다 (홈에서 밀어서 삭제 포함).
			- 방장이 아니면 403 `ROOM_403_2`, 참여 중이 아니거나 이미 삭제했으면 404 `ROOM_404`입니다.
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
			회식에서 나갑니다. 나가면 내 목록과 멤버 목록·인원에서 빠지고, 회식 상세는 404가 됩니다.

			- **방장은 나갈 수 없습니다.** 403 `ROOM_403_1`입니다. 방장은 회식을 삭제합니다.
			- 정산 기능이 보류라 지금은 완료된 회식도 제한 없이 나갈 수 있습니다 (홈에서 밀어서 나가기 포함).
			- 이 회식의 **내 날짜 투표는 지웁니다** (확인창: "나가면 투표와 내 정보가 이 회식에서 사라져요"). 내가 추가한 날짜 후보는 남습니다.
			- 같은 초대 링크로 다시 참여할 수 있습니다. 다시 참여하면 투표는 처음부터 하고, 회사·술은 참여할 때 다시 정합니다.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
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
			초대 링크로 들어온 사람이 참여하기 전에 보는 회식 정보입니다. **토큰 없이** 호출할 수 있습니다.

			- 회식 이름·종류, 방장 이름, 방장 회사(도로명 주소와 `서울 강남구` 같은 짧은 지역 이름), 시간, 참여 인원,
			  확정된 날짜·장소를 돌려줍니다. 확정 전이면 날짜·장소는 `null`입니다.
			- 확정 전이면 날짜 후보(`dateOptions`, 날짜순)와 장소 후보(`venueCandidates`, 올린 순서)도 돌려줍니다.
			  장소 후보는 이름·종류·가까운 역만 있고, 모양은 장소 후보 목록 API의 같은 필드와 같습니다.
			  확정됐거나 후보가 없으면 빈 목록 `[]`입니다 (null이 아님).
			- **멤버 목록은 넣지 않습니다.** 참여한 뒤 회식 상세에서 봅니다.
			  같은 이유로 후보별 표 수·가능 인원, 투표한 사람, 후보를 올린 사람, 1인 금액·주소도 넣지 않습니다.
			- 처음 쓰는 사람의 회사 단계는 `hostOfficeRoadAddress`·`hostOfficeAddressKey`를 기본값으로 채웁니다.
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
			- 회사(`officeRoadAddress` + `officeAddressKey`)와 술 여부(`drinks`)는 **이 회식에만** 저장합니다.
			  화면에서 미리 채운 회사(처음 쓰는 사람은 방장 회사, 기존 사용자는 내 정보 회사)든 바꾼 회사든 고른 값을 보냅니다.
			  미리 채운 회사를 그대로 보내면 저장된 좌표를 다시 쓰고, 새로 고른 주소면 좌표를 조회합니다 (오류는 회식 만들기와 같음).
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
