package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
import com.hoesikday.backend.user.entity.DietTag;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Optional 필드: null이면 유지, Optional.empty()면 삭제 (JSON에서 안 보낸 것과 null을 보낸 것의 구분).
 * record로 바꾸면 이 구분이 깨질 수 있어 setter 클래스로 유지
 */
@Getter
@Setter
@NoArgsConstructor
@Schema(description = "내 정보 수정 요청")
public class UpdateMyInfoRequest {

	@Schema(description = "이름", example = "박대리", maxLength = User.NAME_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "이름을 입력하세요.")
	@Size(max = User.NAME_MAX_LENGTH, message = "이름은 " + User.NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	private String name;

	@Schema(implementation = Long.class, description = "집 근처역 ID (역 검색 결과의 stationId), null이면 삭제",
		example = "19", nullable = true)
	private Optional<Long> homeStationId;

	/** 집 삭제는 homeStationId에 null 전송 */
	@Schema(description = "집 도로명 주소", example = "서울특별시 동작구 동작대로 12-5",
		maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "집 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	private String homeRoadAddress;

	@Schema(description = "집 주소 식별값 (addressKey)", example = "1159010700-115903005007-0-12-5")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	private String homeAddressKey;

	@Schema(description = "못 먹는 음식 코드 (전체 목록)", example = "[\"SEAFOOD\", \"PORK\"]")
	private List<@NotNull(message = "못 먹는 음식에 빈 값이 있습니다.") DietTag> dietTags;

	@Schema(implementation = String.class, description = "못 먹는 음식 직접 입력, null이면 삭제",
		example = "오이, 고수", nullable = true, maxLength = User.DIET_NOTE_MAX_LENGTH)
	private Optional<@Size(max = User.DIET_NOTE_MAX_LENGTH,
		message = "못 먹는 음식 직접 입력은 " + User.DIET_NOTE_MAX_LENGTH + "자 이하로 입력하세요.") String> dietNote;

	@Schema(description = "음주 여부", example = "false")
	private Boolean drinks;

	/** 삭제할 수 없는 항목이라 Optional 미사용, null이면 유지 */
	@Schema(description = "회사 도로명 주소", example = "서울특별시 강남구 테헤란로 152",
		maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회사 주소를 입력하세요.")
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	private String officeRoadAddress;

	@Schema(description = "회사 주소 식별값 (addressKey)", example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	private String officeAddressKey;
}
