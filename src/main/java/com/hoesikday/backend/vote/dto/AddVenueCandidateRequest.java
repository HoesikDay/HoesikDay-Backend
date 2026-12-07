package com.hoesikday.backend.vote.dto;

import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 장소 후보 추가 요청. 둘 중 하나로 보낸다 (섞어 보내면 400 VOTE_400_2).
 * <ul>
 *   <li>검색으로 고른 가게: restaurantId (+ 1인 예상 금액·지도 링크는 선택)</li>
 *   <li>직접 입력: name, stationId, category (+ 1인 예상 금액·지도 링크는 선택)</li>
 * </ul>
 * 어느 쪽인지는 서비스에서 확인한다 (필드 하나의 형식만 보는 Bean Validation으로는 "둘 중 하나"를 표현하기 어렵다).
 */
@Schema(description = "장소 후보 추가 요청. 검색한 가게는 restaurantId만, 직접 입력은 name·stationId·category를 보낸다")
public record AddVenueCandidateRequest(
	@Schema(description = "검색으로 고른 음식점 ID (음식점 검색 결과의 restaurantId). 직접 입력이면 null", example = "1024",
		nullable = true)
	Long restaurantId,

	@Schema(description = "직접 입력: 가게 이름 (앞뒤 공백은 지운다)", example = "을지로 노가리",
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

	/** 검색으로 고른 가게인지 */
	public boolean fromSearch() {
		return restaurantId != null;
	}

	/** 직접 입력 항목이 하나라도 있는지 */
	public boolean hasManualFields() {
		return name != null || stationId != null || category != null;
	}

	/** 직접 입력에 필요한 항목이 다 있는지 (이름은 공백만 있으면 없는 것으로 본다) */
	public boolean hasAllManualFields() {
		return name != null && !name.isBlank() && stationId != null && category != null;
	}
}
