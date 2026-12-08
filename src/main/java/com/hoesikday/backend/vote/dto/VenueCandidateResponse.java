package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.transit.dto.StationSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "장소 후보 한 건과 투표 현황")
public record VenueCandidateResponse(
	@Schema(description = "장소 후보 ID", example = "5")
	Long candidateId,

	@Schema(description = "검색으로 고른 음식점 ID. 직접 입력했거나 음식점이 폐업 처리됐으면 null", example = "1024",
		nullable = true)
	Long restaurantId,

	@Schema(description = "가게 이름", example = "역삼 숯불갈비")
	String name,

	@Schema(description = """
		종류: MEAT(고기/구이), KOREAN(한식), CHINESE(중식), JAPANESE(일식/이자카야), WESTERN(양식), PUB(호프/펍),
		SEAFOOD(해산물), ETC(기타)""", example = "MEAT")
	RestaurantCategory category,

	@Schema(description = "도로명 주소 (검색으로 고른 가게만, 없으면 null)", example = "서울특별시 강남구 테헤란로 152",
		nullable = true)
	String roadAddress,

	@Schema(description = "가까운 역 (직접 입력은 고른 역, 검색한 가게는 2km 안의 가장 가까운 역, 없으면 null)", nullable = true)
	StationSummaryResponse station,

	@Schema(description = "1인 예상 금액 (원). 모르면 null", example = "28000", nullable = true)
	Integer pricePerPerson,

	@Schema(description = "지도 링크. 없으면 null", example = "https://place.map.kakao.com/12345", nullable = true)
	String mapUrl,

	@Schema(description = "후보를 올린 멤버 (나간 멤버도 이름은 보여준다)")
	VoterResponse addedBy,

	@Schema(description = "올린 일시", example = "2026-12-08T10:15:30")
	LocalDateTime addedAt,

	@Schema(description = "표 수 (지금 참석 중인 멤버의 표만)", example = "3")
	int voteCount,

	@Schema(description = "투표한 멤버 (방장 먼저 → 참여한 순서)")
	List<VoterResponse> voters,

	@Schema(description = "내가 투표했는지", example = "true")
	boolean votedByMe,

	@Schema(description = "내가 이 후보를 지울 수 있는지 (방장은 전부, 번개는 내가 올린 후보만, 확정된 회식이면 false)",
		example = "false")
	boolean canDelete,

	@Schema(description = "확정된 장소인지", example = "false")
	boolean confirmed
) {
}
