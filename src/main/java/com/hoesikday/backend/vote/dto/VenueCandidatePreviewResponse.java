package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.transit.dto.StationSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 초대 미리보기에 넣는 장소 후보. 참여 전 사람에게 보여주므로 이름·종류·가까운 역만 둔다.
 * 필드 이름과 모양은 장소 후보 목록({@link VenueCandidateResponse})과 같아서 프론트가 같은 카드를 쓸 수 있다.
 * 올린 사람·투표자·표 수·1인 금액·주소는 넣지 않는다.
 */
@Schema(description = "초대 미리보기의 장소 후보 (이름·종류·가까운 역만)")
public record VenueCandidatePreviewResponse(
	@Schema(description = "가게 이름", example = "역삼 숯불갈비")
	String name,

	@Schema(description = """
		종류: MEAT(고기/구이), KOREAN(한식), CHINESE(중식), JAPANESE(일식/이자카야), WESTERN(양식), PUB(호프/펍),
		SEAFOOD(해산물), ETC(기타)""", example = "MEAT")
	RestaurantCategory category,

	@Schema(description = "가까운 역 (직접 입력은 고른 역, 검색한 가게는 2km 안의 가장 가까운 역, 없으면 null)", nullable = true)
	StationSummaryResponse station
) {

	/** JPQL 생성자 표현식용. 역이 없으면(LEFT JOIN 결과 null) station을 null로 둔다 */
	public VenueCandidatePreviewResponse(String name, RestaurantCategory category, Long stationId, String stationName) {
		this(name, category, stationId == null ? null : new StationSummaryResponse(stationId, stationName));
	}
}
