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
			회식방 장소 탭에서 장소 후보와 후보별 투표 현황을 봅니다.

			- 순서: 표 많은 순 → 먼저 올린 순
			- 한 사람이 여러 후보에 투표할 수 있습니다.
			- 집계에는 **지금 참석 중인 멤버**의 표만 셉니다. 불참으로 바꾼 멤버의 표는 보관만 하고 다시 참석하면 다시 셉니다.
			- 이동 시간·내 막차·택시비는 `GET /api/rooms/{roomId}/venue-candidates/travel-times`로 따로 받아 `candidateId`로
			  합칩니다. 추천 동네는 `GET /api/rooms/{roomId}/areas`입니다.
			- 확정된 회식이면 `roomConfirmed: true`이고, 후보 추가·삭제와 투표가 잠겨 `canAdd`·`canVote`·`canDelete`가 false입니다.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@GetMapping
	public ApiResponse<VenueCandidatesResponse> getCandidates(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(venueVoteService.getCandidates(userId, roomId));
	}

	@Operation(
		summary = "장소 후보별 이동 시간·내 막차·택시비",
		description = """
			장소 탭의 후보마다 **회사에서 / 내 귀가 / 귀가 평균 / 최장** 시간(분)과 **내 막차·택시비**를 봅니다.

			- **역 사이 지하철 시간만** 계산한 추정치입니다 (도보·배차 간격·대기 시간 제외, 버스 제외). 분은 반올림합니다.
			- 역 정하기: 회사는 **내 출발 회사**(이 회식에서 고른 회사, `PATCH .../members/me`로 바꿈. 좌표가 없으면 회식 회사) 위치의 가까운 역(10km 안), 집은 근처역으로 등록했으면 그 역·주소로 등록했으면
			  가까운 역(10km 안), 장소는 후보의 역(검색한 가게는 추가할 때 정한 가까운 역, 직접 입력은 고른 역)입니다.
			- 같은 이름·지역의 역(호선만 다른 같은 역)은 어느 노선으로든 타고 내릴 수 있습니다. 환승은 한 번에 4분입니다.
			- `fromOfficeMinutes`: 내 출발 회사 → 장소. 멤버마다 다를 수 있습니다. 회사 위치가 없거나 근처에 역이 없거나 지하철로 이어지지 않으면 null
			- `myCommuteMinutes`: 장소 → 내 집. 집 정보가 없거나 근처에 역이 없으면 null
			- `averageCommuteMinutes`·`longestCommuteMinutes`: **지금 참석 중이고 귀가 시간을 계산할 수 있는 멤버**의 평균·최장입니다.
			  몇 명 기준인지는 `commuteMemberCount`입니다. 다른 멤버의 개별 시간과 이름은 주지 않습니다.
			- `myLastTrain`: 장소 역에서 이 시각(HH:mm)까지 타면 그날 안에 내 집 역에 갈 수 있는 **막차 출발 시각**입니다.
			  실제 열차 시각표로 계산해, 갈아탈 열차가 이미 끊긴 경우까지 반영합니다 (예: "00:10"은 자정을 넘긴 막차).
			  확정 날짜가 있으면 그 날의 시각표(토·일·공휴일은 휴일), 확정 전이면 평일 시각표입니다.
			  집 정보가 없거나, 장소와 집이 같은 역이거나, 그날 안에 갈 수 없으면 null입니다.
			  여유·임박·끊김은 회식이 끝나는 시각(시작 + 소요 시간)과 비교해 화면에서 정합니다.
			- `myTaxiFare`: 장소 → 내 집 택시비(원) 추정치입니다. 서울 중형택시 요금(기본 4,800원·1.6km, 131m당 100원),
			  거리는 직선거리 × 1.3, 회식이 끝나는 시각 기준 심야 할증(22~23시·02~04시 20%, 23~02시 40%), 100원 단위입니다.
			  집 정보가 없으면 null입니다.
			- 가까운 역이 없는 음식점 후보는 시간·막차가 모두 null입니다 (택시비는 가게 좌표로 계산합니다).
			- 순서는 `candidateId` 순입니다. "귀가 편한 순"은 `averageCommuteMinutes`로 정렬하세요.
			- 참여 중이 아니면 404 `ROOM_404`입니다.
			""")
	@GetMapping("/travel-times")
	public ApiResponse<VenueTravelTimesResponse> getTravelTimes(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId) {
		return ApiResponse.ok(venueTravelTimeService.getTravelTimes(userId, roomId));
	}

	@Operation(
		summary = "장소 후보 추가",
		description = """
			장소 후보를 올립니다. **공식 회식은 방장만**, **번개는 참여자 전원**이 올릴 수 있습니다.

			- 검색으로 고른 가게: 음식점 검색 결과의 `restaurantId`를 보냅니다. 이름·종류·주소는 음식점 정보를 쓰고,
			  가까운 역(2km 안)은 서버가 정합니다. 예) `{"restaurantId": 1024}`
			- 직접 입력: `name`, `stationId`(역 검색 결과), `category`를 모두 보냅니다.
			  예) `{"name": "을지로 노가리", "stationId": 21, "category": "PUB", "pricePerPerson": 28000}`
			- 1인 예상 금액(`pricePerPerson`)과 지도 링크(`mapUrl`)는 두 경우 모두 선택입니다.
			- 둘을 섞어 보내거나 직접 입력 항목이 빠지면 400 `VOTE_400_2`입니다.
			- 이미 이 회식의 후보인 가게는 409 `VOTE_409_4`입니다. 삭제한 후보의 가게는 다시 올릴 수 있습니다.
			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			  직접 입력은 같은 이름이어도 막지 않습니다.
			- 없거나 폐업한 음식점은 404 `RESTAURANT_404`, 없는 역은 404 `TRANSIT_404_1`입니다.
			- 회식 만들기 단계에서 고른 후보는 회식을 만든 뒤(`POST /api/rooms`) 후보마다 이 API를 부릅니다.
			- 응답은 바뀐 장소 후보 목록입니다.
			- 공식 회식에서 방장이 아니면 403 `ROOM_403_2`, 참여 중이 아니면 404 `ROOM_404`입니다.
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
			장소 후보를 삭제합니다. **방장은 모든 후보**, **번개에서는 내가 올린 후보만** 지울 수 있습니다.

			- 공식 회식에서 방장이 아니면 403 `ROOM_403_2`, 번개에서 남이 올린 후보면 403 `VOTE_403_1`입니다.
			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 이 회식의 후보가 아니면(이미 삭제한 후보 포함) 404 `VOTE_404_2`입니다.
			- 응답은 바뀐 장소 후보 목록입니다. 목록의 `canDelete`로 삭제 버튼을 보여줄지 정합니다.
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
			이 후보에 투표합니다 (👍). 이미 투표했으면 그대로 둡니다. 여러 후보에 투표할 수 있습니다.

			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 불참(회식 상세 `me.attending: false`) 중에는 할 수 없습니다 → 409 `VOTE_409_3`
			- 응답은 바뀐 장소 후보 목록입니다 (`votedByMe`에 내 투표).
			- 이 회식의 후보가 아니면 404 `VOTE_404_2`, 참여 중이 아니면 404 `ROOM_404`입니다.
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
			이 후보의 내 표를 취소합니다. 투표하지 않은 상태에서 보내도 성공입니다.

			- 확정된 회식에서는 할 수 없습니다 → 409 `VOTE_409_6`. 방장이 확정을 취소하면 다시 열립니다.
			- 불참 중에는 할 수 없습니다 → 409 `VOTE_409_3`
			- 응답은 바뀐 장소 후보 목록입니다.
			""")
	@DeleteMapping("/{candidateId}/votes/me")
	public ApiResponse<VenueCandidatesResponse> cancelVote(@CurrentUser Long userId,
		@Parameter(description = "회식 ID", example = "12") @PathVariable Long roomId,
		@Parameter(description = "장소 후보 ID", example = "5") @PathVariable Long candidateId) {
		return ApiResponse.ok(venueVoteService.cancelVote(userId, roomId, candidateId));
	}
}
