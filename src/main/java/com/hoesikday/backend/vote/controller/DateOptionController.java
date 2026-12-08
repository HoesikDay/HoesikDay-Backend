package com.hoesikday.backend.vote.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.vote.dto.AddDateOptionRequest;
import com.hoesikday.backend.vote.dto.DateOptionsResponse;
import com.hoesikday.backend.vote.dto.VoteRequest;
import com.hoesikday.backend.vote.dto.VoterResponse;
import com.hoesikday.backend.vote.service.DateVoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "날짜 투표", description = "날짜 후보 추가·삭제, 날짜별 돼요/애매해요/안 돼요 투표")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/date-options")
public class DateOptionController {

	private final DateVoteService dateVoteService;

	@Operation(
		summary = "날짜 후보와 투표 현황",
		description = """
			회식방 일정 탭에서 날짜 후보와 후보별 투표 현황을 봅니다.

			- 순서: 돼요 많은 순 → 애매해요 적은 순 → 날짜 빠른 순
			- 집계에는 **지금 참석 중인 멤버**의 응답만 셉니다. 불참으로 바꾼 멤버의 응답은 보관만 하고 다시 참석하면 다시 셉니다.
			- 필수 멤버가 안 돼요를 누른 날은 `requiredMemberUnavailable: true`입니다 (순서는 바꾸지 않음).
			- 익명(`anonymous: true`, 공식 회식)이면 애매해요·안 돼요를 누른 사람의 이름을 주지 않습니다.
			  인원은 그대로 주고, 필수 멤버의 안 돼요는 이름을 줍니다.
			- 확정된 회식이면 `roomConfirmed: true`이고, 후보 추가·삭제와 투표가 잠겨 `canManageOptions`·`canVote`가 false입니다.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@GetMapping
	public ApiResponse<DateOptionsResponse> getDateOptions(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(dateVoteService.getDateOptions(userId, roomId));
	}

	@Operation(
		summary = "날짜 후보 추가",
		description = """
			날짜 후보를 추가합니다. **공식 회식은 방장만**, **번개는 참여자 전원**이 추가할 수 있습니다.

			- 오늘(한국 날짜)부터 추가할 수 있습니다. 지난 날짜는 400 `VOTE_400_1`입니다.
			- 이미 후보에 있는 날짜는 409 `VOTE_409_1`입니다. 삭제한 날짜는 다시 추가할 수 있습니다.
			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 후보 개수 제한은 없습니다.
			- 응답은 바뀐 날짜 후보 목록입니다.
			- 공식 회식에서 방장이 아니면 403 `ROOM_403_2`, 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DateOptionsResponse> addDateOption(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Valid @RequestBody AddDateOptionRequest request) {
		return ApiResponse.ok(dateVoteService.addDateOption(userId, roomId, request.date()));
	}

	@Operation(
		summary = "날짜 후보 삭제",
		description = """
			날짜 후보를 삭제합니다. 권한은 추가와 같습니다 (공식 = 방장만, 번개 = 전원).

			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 이 회식의 후보가 아니면(이미 삭제한 후보 포함) 404 `VOTE_404_1`입니다.
			- 응답은 바뀐 날짜 후보 목록입니다.
			""")
	@DeleteMapping("/{dateOptionId}")
	public ApiResponse<DateOptionsResponse> deleteDateOption(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "날짜 후보 ID", example = "7") @PathVariable Long dateOptionId) {
		return ApiResponse.ok(dateVoteService.deleteDateOption(userId, roomId, dateOptionId));
	}

	@Operation(
		summary = "날짜 투표 (내 응답 저장·변경)",
		description = """
			이 날짜에 돼요(`YES`) / 애매해요(`MAYBE`) / 안 돼요(`NO`)로 응답합니다. 처음 응답과 변경 모두 이 요청입니다.

			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 불참(회식 상세 `me.attending: false`) 중에는 할 수 없습니다 → 409 `VOTE_409_3`. 참석으로 바꾼 뒤 투표합니다.
			- 응답은 바뀐 날짜 후보 목록입니다 (`myAnswer`에 내 응답).
			- 이 회식의 후보가 아니면 404 `VOTE_404_1`, 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@PutMapping("/{dateOptionId}/votes/me")
	public ApiResponse<DateOptionsResponse> vote(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "날짜 후보 ID", example = "7") @PathVariable Long dateOptionId,
		@Valid @RequestBody VoteRequest request) {
		return ApiResponse.ok(dateVoteService.vote(userId, roomId, dateOptionId, request.answer()));
	}

	@Operation(
		summary = "날짜 투표 취소",
		description = """
			이 날짜의 내 응답을 지워 미응답으로 되돌립니다. 응답하지 않은 상태에서 보내도 성공입니다.

			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 불참 중에는 할 수 없습니다 → 409 `VOTE_409_3`
			- 응답은 바뀐 날짜 후보 목록입니다.
			""")
	@DeleteMapping("/{dateOptionId}/votes/me")
	public ApiResponse<DateOptionsResponse> cancelVote(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "날짜 후보 ID", example = "7") @PathVariable Long dateOptionId) {
		return ApiResponse.ok(dateVoteService.cancelVote(userId, roomId, dateOptionId));
	}

	@Operation(
		summary = "날짜 후보의 미응답 멤버",
		description = """
			이 날짜에 아직 응답하지 않은 멤버입니다 (방장 먼저 → 참여한 순서). 불참 멤버는 투표할 수 없으므로 빠집니다.

			- 익명 회식이어도 보여줍니다. 응답하지 않았다는 것만 알 수 있고, 무엇을 골랐는지는 드러나지 않습니다.
			""")
	@GetMapping("/{dateOptionId}/non-voters")
	public ApiResponse<List<VoterResponse>> getNonVoters(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "날짜 후보 ID", example = "7") @PathVariable Long dateOptionId) {
		return ApiResponse.ok(dateVoteService.getNonVoters(userId, roomId, dateOptionId));
	}
}
