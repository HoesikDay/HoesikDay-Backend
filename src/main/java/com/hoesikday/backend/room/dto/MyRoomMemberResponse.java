package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.AddressAreas;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.user.dto.DietTagResponse;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 본인에게만 응답. 집 주소는 회식 응답 중 여기에만 포함 */
@Schema(description = "이 회식의 내 정보 (본인에게만 응답, 집 포함)")
public record MyRoomMemberResponse(
	@Schema(description = "내 참여 ID", example = "1")
	Long memberId,

	@Schema(description = "집 유형: STA(근처역) / ADD(주소). 집을 아직 정하지 않았으면 STA이고 둘 다 null", example = "STA")
	HomeType homeType,

	@Schema(description = "집 근처역 (homeType = STA일 때, 없으면 null). 역 검색 결과와 같은 형식", nullable = true)
	StationSearchResponse homeStation,

	@Schema(description = "집 도로명 주소 (homeType = ADD일 때, 없으면 null)", example = "서울특별시 동작구 동작대로 12-5",
		nullable = true)
	String homeRoadAddress,

	@Schema(description = "이 회식에서 출발하는 회사 도로명 주소", example = "서울특별시 강남구 테헤란로 28")
	String officeRoadAddress,

	@Schema(description = "이 회식 회사의 주소 식별값 (예전 데이터는 null)", example = "1168010100-116803122010-0-28-0",
		nullable = true)
	String officeAddressKey,

	@Schema(description = "이 회식 회사의 짧은 지역 이름", example = "서울 강남구")
	String officeArea,

	@Schema(description = "참석 여부 (기본값 true, false면 불참)", example = "true")
	boolean attending,

	@Schema(description = "이 회식에서의 음주 여부", example = "true")
	boolean drinks,

	@Schema(description = "못 먹는 음식 (내 정보 값, 없으면 빈 목록)")
	List<DietTagResponse> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력 (없으면 null)", nullable = true)
	String dietNote
) {

	/** homeStation: 집 근처역 묶음, 없으면 null */
	public static MyRoomMemberResponse of(RoomMember me, StationSearchResponse homeStation) {
		User user = me.getUser();
		return new MyRoomMemberResponse(
			me.getId(),
			user.getHomeType(),
			homeStation,
			user.getHomeRoadAddress(),
			me.getOfficeRoadAddress(),
			me.getOfficeAddressKey(),
			AddressAreas.of(me.getOfficeRoadAddress()),
			me.isAttending(),
			me.isDrinks(),
			user.getDietTags().stream().map(DietTagResponse::of).toList(),
			user.getDietNote());
	}
}
