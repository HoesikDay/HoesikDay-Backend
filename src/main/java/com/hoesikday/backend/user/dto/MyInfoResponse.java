package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "내 정보")
public record MyInfoResponse(
	@Schema(description = "사용자 ID", example = "1")
	Long userId,

	@Schema(description = "이름", example = "박대리")
	String name,

	@Schema(description = "집 근처역 (고르지 않았으면 null). 역 검색 결과와 같은 형식이다", nullable = true)
	StationSearchResponse homeStation,

	@Schema(description = "못 먹는 음식 (없으면 빈 목록)")
	List<DietTagResponse> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력 (없으면 null)", example = "오이, 고수", nullable = true)
	String dietNote,

	@Schema(description = "음주 여부 (true = 마셔요)", example = "true")
	boolean drinks,

	@Schema(description = "회사 도로명 주소 (회식을 만들거나 참여할 때 입력, 아직 없으면 null)",
		example = "서울특별시 강남구 테헤란로 152", nullable = true)
	String officeRoadAddress
) {

	/** homeStation: 집 근처역 묶음 (근처역이 없으면 null) */
	public static MyInfoResponse of(User user, StationSearchResponse homeStation) {
		return new MyInfoResponse(
			user.getId(),
			user.getName(),
			homeStation,
			user.getDietTags().stream().map(DietTagResponse::of).toList(),
			user.getDietNote(),
			user.isDrinks(),
			user.getOfficeRoadAddress());
	}
}
