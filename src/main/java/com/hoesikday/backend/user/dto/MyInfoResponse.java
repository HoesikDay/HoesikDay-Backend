package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 내 정보. 집 주소가 들어 있어 본인에게만 준다 */
@Schema(description = "내 정보 (본인만 받는다, 집 포함)")
public record MyInfoResponse(
	@Schema(description = "사용자 ID", example = "1")
	Long userId,

	@Schema(description = "이름", example = "박대리")
	String name,

	@Schema(description = "집 유형: STA(근처역) / ADD(주소). 집을 아직 정하지 않았으면 STA이고 근처역·주소 모두 null", example = "ADD")
	HomeType homeType,

	@Schema(description = "집 근처역 (homeType = STA일 때, 고르지 않았으면 null). 역 검색 결과와 같은 형식이다", nullable = true)
	StationSearchResponse homeStation,

	@Schema(description = "집 도로명 주소 (homeType = ADD일 때, 아니면 null)", example = "서울특별시 동작구 동작대로 12-5",
		nullable = true)
	String homeRoadAddress,

	@Schema(description = "집 주소 식별값 (homeType = ADD일 때, 아니면 null)", example = "1159010700-115903005007-0-12-5",
		nullable = true)
	String homeAddressKey,

	@Schema(description = "집 주소에서 가장 가까운 역 (homeType = ADD일 때, 10km 안에 역이 없으면 null). 저장하지 않고 조회할 때 계산한다",
		nullable = true)
	StationSearchResponse homeNearestStation,

	@Schema(description = "못 먹는 음식 (없으면 빈 목록)")
	List<DietTagResponse> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력 (없으면 null)", example = "오이, 고수", nullable = true)
	String dietNote,

	@Schema(description = "음주 여부 (true = 마셔요)", example = "true")
	boolean drinks,

	@Schema(description = "회사 도로명 주소 (회식을 만들거나 참여할 때 입력, 아직 없으면 null)",
		example = "서울특별시 강남구 테헤란로 152", nullable = true)
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값. 회식 참여 화면이 내 회사를 미리 채울 때 officeAddressKey로 함께 보낸다 (없으면 null)",
		example = "1168010100-116803122010-0-152-0", nullable = true)
	String officeAddressKey
) {

	/**
	 * @param homeStation        집 근처역 묶음 (근처역이 없으면 null)
	 * @param homeNearestStation 집 주소의 가장 가까운 역 묶음 (집이 주소가 아니거나 10km 안에 없으면 null)
	 */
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
