package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 초대 링크로 회식에 참여하는 요청. 회사·술 여부는 이 회식에만 저장한다.
 * 회사 기본값(처음 쓰는 사람 = 방장 회사, 기존 사용자 = 내 정보 회사)은 화면이 미리 채우고, 서버는 보낸 값을 그대로 저장한다.
 */
@Schema(description = "회식 참여 요청")
public record JoinRoomRequest(
	@Schema(description = "이 회식에서 출발하는 회사 도로명 주소 (주소 검색 결과의 roadAddress, 또는 미리보기의 hostOfficeRoadAddress)",
		example = "서울특별시 강남구 테헤란로 28", maxLength = User.OFFICE_ADDRESS_MAX_LENGTH)
	@NotBlank(message = "회사 주소를 입력하세요.")
	@Size(max = User.OFFICE_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + User.OFFICE_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	String officeRoadAddress,

	@Schema(description = "이 회식에서 술을 마시는지. 없으면 내 정보의 음주 여부를 쓴다. 내 정보는 바꾸지 않는다",
		example = "true", nullable = true)
	Boolean drinks
) {
}
