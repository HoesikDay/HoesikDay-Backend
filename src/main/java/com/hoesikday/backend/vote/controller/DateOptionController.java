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
			- 참여자만 가능
			- 순서: 돼요 많은 순 → 애매해요 적은 순 → 날짜 빠른 순
			- 지금 참석 중인 멤버의 응답만 집계, 불참 멤버의 응답은 보관했다가 다시 참석하면 집계
			- `requiredMemberUnavailable`: 필수 멤버가 안 돼요를 누른 날
			- `anonymous`가 true면 애매해요, 안 돼요 이름 숨김 (인원과 필수 멤버의 안 돼요는 표시)
			- `roomConfirmed`가 true면 후보 추가, 삭제와 투표 불가

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@GetMapping
	public ApiResponse<DateOptionsResponse> getDateOptions(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(dateVoteService.getDateOptions(userId, roomId));
	}

	@Operation(
		summary = "날짜 후보 추가",
		description = """
			- 공식 회식은 방장만, 번개는 참여자 전원 가능
			- 오늘(한국 시간)부터 추가 가능, 개수 제한 없음, 삭제한 날짜도 다시 추가 가능
			- 응답은 바뀐 날짜 후보 목록

			**오류**
			- 400 `VOTE_400_1`: 지난 날짜
			- 403 `ROOM_403_2`: 공식 회식에서 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 409 `VOTE_409_1`: 이미 있는 날짜
			- 409 `VOTE_409_6`: 확정된 회식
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
			- 공식 회식은 방장만, 번개는 참여자 전원 가능
			- 응답은 바뀐 날짜 후보 목록

			**오류**
			- 403 `ROOM_403_2`: 공식 회식에서 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_1`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			- 409 `VOTE_409_6`: 확정된 회식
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
			- 돼요(`YES`) / 애매해요(`MAYBE`) / 안 돼요(`NO`), 첫 응답과 변경 모두 이 API 사용
			- 응답은 바뀐 날짜 후보 목록 (`myAnswer`에 내 응답)

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_1`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			- 409 `VOTE_409_3`: 불참 중, 참석으로 바꾼 뒤 투표 가능
			- 409 `VOTE_409_6`: 확정된 회식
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
			- 내 응답을 지워 미응답으로 변경, 응답이 없어도 성공
			- 응답은 바뀐 날짜 후보 목록

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_1`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			- 409 `VOTE_409_3`: 불참 중
			- 409 `VOTE_409_6`: 확정된 회식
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
			- 방장 먼저, 그다음 참여한 순서, 불참 멤버는 제외
			- 익명 회식이어도 이름 표시

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_1`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			""")
	@GetMapping("/{dateOptionId}/non-voters")
	public ApiResponse<List<VoterResponse>> getNonVoters(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "날짜 후보 ID", example = "7") @PathVariable Long dateOptionId) {
		return ApiResponse.ok(dateVoteService.getNonVoters(userId, roomId, dateOptionId));
	}
}
