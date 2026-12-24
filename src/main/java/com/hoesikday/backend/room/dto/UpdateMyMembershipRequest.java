package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 이 회식(room_members)에만 저장, 내 정보(users)는 유지. 지울 수 있는 항목이 없어 null이면 유지 */
@Schema(description = "이 회식의 내 정보 변경 요청 (보낸 항목만 변경, 내 정보는 유지)")
public record UpdateMyMembershipRequest(
	@Schema(description = "이 회식에서 출발하는 회사 도로명 주소 (주소 검색 결과의 roadAddress)",
		example = "경기도 성남시 분당구 판교역로 166", maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회사 주소를 입력하세요.")
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값 (주소 검색 결과의 addressKey), officeRoadAddress와 함께 전송", example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	String officeAddressKey,

	@Schema(description = "이 회식에서의 음주 여부", example = "false")
	Boolean drinks,

	@Schema(description = "참석 여부 (false면 불참)", example = "false")
	Boolean attending
) {
}
