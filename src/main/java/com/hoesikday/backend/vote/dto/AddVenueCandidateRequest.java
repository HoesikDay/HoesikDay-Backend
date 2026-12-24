package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 검색한 가게(restaurantId)와 직접 입력(name, stationId, category) 중 하나만 전송.
 * Bean Validation으로는 "둘 중 하나"를 표현하기 어려워 서비스에서 확인
 */
@Schema(description = "장소 후보 추가 요청 (검색한 가게는 restaurantId만, 직접 입력은 name·stationId·category 전송)")
public record AddVenueCandidateRequest(
	@Schema(description = "검색으로 고른 음식점 ID (음식점 검색 결과의 restaurantId). 직접 입력이면 null", example = "1024",
		nullable = true)
	Long restaurantId,

	@Schema(description = "직접 입력: 가게 이름", example = "을지로 노가리",
		maxLength = VenueCandidate.MANUAL_NAME_MAX_LENGTH, nullable = true)
	@Size(max = VenueCandidate.MANUAL_NAME_MAX_LENGTH,
		message = "가게 이름은 " + VenueCandidate.MANUAL_NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	String name,

	@Schema(description = "직접 입력: 가까운 역 (역 검색 결과의 stationId)", example = "21", nullable = true)
	Long stationId,

	@Schema(description = """
		직접 입력: 종류. MEAT(고기/구이), KOREAN(한식), CHINESE(중식), JAPANESE(일식/이자카야), WESTERN(양식),
		PUB(호프/펍), SEAFOOD(해산물), ETC(기타)""", example = "PUB", nullable = true)
	RestaurantCategory category,

	@Schema(description = "1인 예상 금액 (원, 선택)", example = "28000", nullable = true)
	@Positive(message = "1인 예상 금액은 0보다 커야 합니다.")
	@Max(value = 10_000_000, message = "1인 예상 금액은 1,000만 원 이하로 입력하세요.")
	Integer pricePerPerson,

	@Schema(description = "지도 링크 (선택, http:// 또는 https://로 시작)", example = "https://place.map.kakao.com/12345",
		maxLength = VenueCandidate.MAP_URL_MAX_LENGTH, nullable = true)
	@Size(max = VenueCandidate.MAP_URL_MAX_LENGTH,
		message = "지도 링크는 " + VenueCandidate.MAP_URL_MAX_LENGTH + "자 이하여야 합니다.")
	@Pattern(regexp = "^\\s*(https?://\\S+)?\\s*$", flags = Pattern.Flag.CASE_INSENSITIVE,
		message = "지도 링크는 http:// 또는 https://로 시작하는 주소여야 합니다.")
	String mapUrl
) {

	public boolean fromSearch() {
		return restaurantId != null;
	}

	public boolean hasManualFields() {
		return name != null || stationId != null || category != null;
	}

	/** 이름은 공백만 있으면 없는 것으로 처리 */
	public boolean hasAllManualFields() {
		return name != null && !name.isBlank() && stationId != null && category != null;
	}
}
