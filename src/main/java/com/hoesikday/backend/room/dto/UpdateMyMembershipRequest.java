package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 이 회식의 내 정보 변경 (회식 상세 하단 "내 정보"): 보낸 항목만 바꾼다.
 * 회사는 officeRoadAddress와 officeAddressKey를 함께 보낸다 (하나만 보내면 400).
 * 모두 지우기가 없어서(null = 그대로) Optional 없이 record로 받는다.
 * 모두 이 회식(room_members)에만 저장하고 내 정보(users)는 바꾸지 않는다.
 * 집·못 먹는 음식은 모든 회식이 같이 쓰는 내 정보라 PATCH /api/users/me로 바꾼다.
 */
@Schema(description = "이 회식의 내 정보 변경 요청 (보낸 항목만 바꾼다, 내 정보는 그대로)")
public record UpdateMyMembershipRequest(
	@Schema(description = "이 회식에서 출발하는 회사 도로명 주소 (주소 검색 결과의 roadAddress). 지울 수 없다",
		example = "경기도 성남시 분당구 판교역로 166", maxLength = User.OFFICE_ADDRESS_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회사 주소를 입력하세요.")
	@Size(max = User.OFFICE_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + User.OFFICE_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값 (주소 검색 결과의 addressKey). officeRoadAddress와 함께 보낸다", example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	String officeAddressKey,

	@Schema(description = "이 회식에서 술을 마시는지", example = "false")
	Boolean drinks,

	@Schema(description = "참석하는지. 갑작스러운 사정으로 못 가면 false(불참), 다시 갈 수 있으면 true", example = "false")
	Boolean attending
) {
}
