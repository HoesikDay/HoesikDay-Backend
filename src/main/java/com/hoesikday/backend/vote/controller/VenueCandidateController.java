package com.hoesikday.backend.vote.controller;

import com.hoesikday.backend.global.auth.CurrentUser;
import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.dto.VenueCandidatesResponse;
import com.hoesikday.backend.vote.dto.VenueTravelTimesResponse;
import com.hoesikday.backend.vote.service.VenueTravelTimeService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

@Tag(name = "장소 투표", description = "장소 후보 추가·삭제, 후보별 좋아요 투표, 후보별 이동 시간")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms/{roomId}/venue-candidates")
public class VenueCandidateController {

	private final VenueVoteService venueVoteService;
	private final VenueTravelTimeService venueTravelTimeService;

	@Operation(
		summary = "장소 후보와 투표 현황",
		description = """
			- 참여자만 가능
			- 순서: 표 많은 순 → 먼저 올린 순
			- 지금 참석 중인 멤버의 표만 집계, 불참 멤버의 표는 보관했다가 다시 참석하면 집계
			- 이동 시간과 내 막차는 `GET /api/rooms/{roomId}/venue-candidates/travel-times`로 조회 후 `candidateId`로 병합
			- `roomConfirmed`가 true면 후보 추가, 삭제와 투표 불가

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@GetMapping
	public ApiResponse<VenueCandidatesResponse> getCandidates(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(venueVoteService.getCandidates(userId, roomId));
	}

	@Operation(
		summary = "장소 후보별 이동 시간·내 막차",
		description = """
			- 후보별 이동 시간(분, 반올림)과 내 막차, `candidateId` 순
			- 한 응답의 후보는 모두 같은 `source`로 계산
			- `source: KAKAO`(확정 전): 카카오 대중교통의 가장 빠른 경로 (걷기와 버스 포함, 대기 시간 제외).
			  조회 시점 기준이라 밤 귀가 시간과 다를 수 있음. 화면에 "경로 정보: 카카오 길찾기" 표시 필요
			- `source: ESTIMATE`(확정된 회식, 카카오 한도 초과 또는 장애): 역 사이 지하철 시간만 계산해 실제보다 짧음.
			  후보끼리 비교하는 용도, 화면에 "추정" 표시 필요
			- `fromOfficeMinutes`: 내 출발 회사 → 장소, `myCommuteMinutes`: 장소 → 내 집. 위치를 모르거나 경로가 없으면 null
			- `averageCommuteMinutes`, `longestCommuteMinutes`: 귀가 시간을 계산할 수 있는 참석자 `commuteMemberCount`명 기준
			- `myLastTrain`: 그날 안에 집 역까지 갈 수 있는 막차 출발 시각(HH:mm), 환승까지 반영.
			  확정 날짜의 시각표 사용, 확정 전이면 평일 기준. 집 정보가 없거나, 집과 같은 역이거나, 갈 수 없으면 null
			- 택시비는 가는 길 API(`to=HOME`)의 `taxi`로 조회

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			""")
	@GetMapping("/travel-times")
	public ApiResponse<VenueTravelTimesResponse> getTravelTimes(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(venueTravelTimeService.getTravelTimes(userId, roomId));
	}

	@Operation(
		summary = "장소 후보 추가",
		description = """
			- 공식 회식은 방장만, 번개는 참여자 전원 가능
			- 검색한 가게: `restaurantId`만 전송 (예: `{"restaurantId": 1024}`)
			- 직접 입력: `name`, `stationId`, `category` 모두 전송, 같은 이름도 가능
			  (예: `{"name": "을지로 노가리", "stationId": 21, "category": "PUB", "pricePerPerson": 28000}`)
			- `pricePerPerson`과 `mapUrl`은 두 경우 모두 선택
			- 회식 만들기 단계에서 고른 후보는 회식 생성 후 후보마다 호출
			- 응답은 바뀐 장소 후보 목록

			**오류**
			- 400 `VOTE_400_2`: 검색한 가게와 직접 입력을 섞거나 직접 입력 항목이 빠짐
			- 403 `ROOM_403_2`: 공식 회식에서 방장이 아님
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `RESTAURANT_404`: 없거나 폐업한 음식점
			- 404 `TRANSIT_404_1`: 없는 역
			- 409 `VOTE_409_4`: 이미 후보인 가게
			- 409 `VOTE_409_6`: 확정된 회식
			""")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<VenueCandidatesResponse> addCandidate(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Valid @RequestBody AddVenueCandidateRequest request) {
		return ApiResponse.ok(venueVoteService.addCandidate(userId, roomId, request));
	}

	@Operation(
		summary = "장소 후보 삭제",
		description = """
			- 방장은 모든 후보, 번개의 참여자는 본인이 올린 후보만 삭제 가능
			- 삭제 버튼 표시는 목록의 `canDelete` 기준
			- 응답은 바뀐 장소 후보 목록

			**오류**
			- 403 `ROOM_403_2`: 공식 회식에서 방장이 아님
			- 403 `VOTE_403_1`: 번개에서 다른 사람이 올린 후보
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_2`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			- 409 `VOTE_409_6`: 확정된 회식
			""")
	@DeleteMapping("/{candidateId}")
	public ApiResponse<VenueCandidatesResponse> deleteCandidate(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "장소 후보 ID", example = "5") @PathVariable Long candidateId) {
		return ApiResponse.ok(venueVoteService.deleteCandidate(userId, roomId, candidateId));
	}

	@Operation(
		summary = "장소 투표",
		description = """
			- 여러 후보에 투표 가능, 이미 투표했어도 성공
			- 응답은 바뀐 장소 후보 목록 (`votedByMe`에 내 투표)

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_2`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			- 409 `VOTE_409_3`: 불참 중, 참석으로 바꾼 뒤 투표 가능
			- 409 `VOTE_409_6`: 확정된 회식
			""")
	@PutMapping("/{candidateId}/votes/me")
	public ApiResponse<VenueCandidatesResponse> vote(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "장소 후보 ID", example = "5") @PathVariable Long candidateId) {
		return ApiResponse.ok(venueVoteService.vote(userId, roomId, candidateId));
	}

	@Operation(
		summary = "장소 투표 취소",
		description = """
			- 투표하지 않았어도 성공
			- 응답은 바뀐 장소 후보 목록

			**오류**
			- 404 `ROOM_404`: 없는 회식이거나 참여 중이 아님
			- 404 `VOTE_404_2`: 이 회식의 후보가 아님 (삭제된 후보 포함)
			- 409 `VOTE_409_3`: 불참 중
			- 409 `VOTE_409_6`: 확정된 회식
			""")
	@DeleteMapping("/{candidateId}/votes/me")
	public ApiResponse<VenueCandidatesResponse> cancelVote(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "장소 후보 ID", example = "5") @PathVariable Long candidateId) {
		return ApiResponse.ok(venueVoteService.cancelVote(userId, roomId, candidateId));
	}
}
