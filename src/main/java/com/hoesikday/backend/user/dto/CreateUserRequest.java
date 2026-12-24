package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
import jakarta.validation.constraints.Pattern;
import com.hoesikday.backend.user.entity.DietTag;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 이름만 필수. 집은 근처역(homeStationId)과 주소(homeRoadAddress + homeAddressKey) 중 하나만 전송 */
@Schema(description = "사용자 생성 요청")
public record CreateUserRequest(
	@Schema(description = "이름", example = "박대리", maxLength = User.NAME_MAX_LENGTH)
	@NotBlank(message = "이름을 입력하세요.")
	@Size(max = User.NAME_MAX_LENGTH, message = "이름은 " + User.NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	String name,

	@Schema(description = "집 근처역 ID (역 검색 결과의 stationId)", example = "19", nullable = true)
	Long homeStationId,

	@Schema(description = "집 도로명 주소", nullable = true,
		example = "서울특별시 동작구 동작대로 12-5", maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "집 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	String homeRoadAddress,

	@Schema(description = "집 주소 식별값 (addressKey)", nullable = true,
		example = "1159010700-115903005007-0-12-5")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	String homeAddressKey,

	@Schema(description = "회사 도로명 주소", nullable = true,
		example = "서울특별시 강남구 테헤란로 152", maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값 (addressKey)", nullable = true,
		example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	String officeAddressKey,

	@Schema(description = "못 먹는 음식 코드", example = "[\"SEAFOOD\", \"PORK\"]", nullable = true)
	List<@NotNull(message = "못 먹는 음식에 빈 값이 있습니다.") DietTag> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력", example = "오이, 고수", nullable = true,
		maxLength = User.DIET_NOTE_MAX_LENGTH)
	@Size(max = User.DIET_NOTE_MAX_LENGTH,
		message = "못 먹는 음식 직접 입력은 " + User.DIET_NOTE_MAX_LENGTH + "자 이하로 입력하세요.")
	String dietNote,

	@Schema(description = "음주 여부 (기본값 true)", example = "true", nullable = true)
	Boolean drinks
) {
}
