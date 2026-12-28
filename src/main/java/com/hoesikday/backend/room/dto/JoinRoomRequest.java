package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
import jakarta.validation.constraints.Pattern;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 회사·술 여부는 이 회식에만 저장. 회사 기본값은 화면이 미리 채우고 서버는 받은 값을 그대로 저장 */
@Schema(description = "회식 참여 요청")
public record JoinRoomRequest(
	@Schema(description = "이 회식에서 출발하는 회사 도로명 주소 (주소 검색 결과의 roadAddress, 또는 미리보기의 hostOfficeRoadAddress)",
		example = "서울특별시 강남구 테헤란로 28", maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@NotBlank(message = "회사 주소를 입력하세요.")
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값 (주소 검색 결과의 addressKey, 또는 미리보기의 hostOfficeAddressKey·내 정보의 officeAddressKey)", example = "1168010100-116803122010-0-152-0")
	@NotBlank(message = "주소를 검색해서 고르세요.")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	String officeAddressKey,

	@Schema(description = "이 회식에서의 음주 여부, 없으면 내 정보의 음주 여부 사용",
		example = "true", nullable = true)
	Boolean drinks
) {
}
