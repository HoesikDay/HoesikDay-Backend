package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 집 주소를 포함해 본인에게만 응답 */
@Schema(description = "내 정보")
public record MyInfoResponse(
	@Schema(description = "사용자 ID", example = "1")
	Long userId,

	@Schema(description = "이름", example = "박대리")
	String name,

	@Schema(description = "집 유형: STA(근처역), ADD(주소)", example = "ADD")
	HomeType homeType,

	@Schema(description = "집 근처역", nullable = true)
	StationSearchResponse homeStation,

	@Schema(description = "집 도로명 주소", example = "서울특별시 동작구 동작대로 12-5",
		nullable = true)
	String homeRoadAddress,

	@Schema(description = "집 주소 식별값 (addressKey)", example = "1159010700-115903005007-0-12-5",
		nullable = true)
	String homeAddressKey,

	@Schema(description = "집 주소에서 가장 가까운 역 (10km 안에 없으면 null)",
		nullable = true)
	StationSearchResponse homeNearestStation,

	@Schema(description = "못 먹는 음식")
	List<DietTagResponse> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력", example = "오이, 고수", nullable = true)
	String dietNote,

	@Schema(description = "음주 여부", example = "true")
	boolean drinks,

	@Schema(description = "회사 도로명 주소",
		example = "서울특별시 강남구 테헤란로 152", nullable = true)
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값 (addressKey)",
		example = "1168010100-116803122010-0-152-0", nullable = true)
	String officeAddressKey
) {

	public static MyInfoResponse of(User user, StationSearchResponse homeStation, StationSearchResponse homeNearestStation) {
		return new MyInfoResponse(
			user.getId(),
			user.getName(),
			user.getHomeType(),
			homeStation,
			user.getHomeRoadAddress(),
			user.getHomeAddressKey(),
			homeNearestStation,
			user.getDietTags().stream().map(DietTagResponse::of).toList(),
			user.getDietNote(),
			user.isDrinks(),
			user.getOfficeRoadAddress(),
			user.getOfficeAddressKey());
	}
}
