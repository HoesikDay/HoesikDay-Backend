package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.address.client.BuildingKey;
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
 * 내 정보 수정 (PATCH): 보낸 항목만 바꾸고, 보내지 않은 항목은 그대로 둔다.
 * 화면에서 항목마다 "변경"으로 고치므로 바꾼 항목만 보내도 되고, 전체를 보내도 된다.
 * <p>
 * 근처역과 직접 입력은 "지우기"가 있어서 세 상태를 구분해야 한다. 그래서 {@link Optional} 필드로 받는다.
 * <ul>
 *   <li>항목이 없음 → 필드 null → 그대로 둔다</li>
 *   <li>{@code "homeStationId": null} → Optional.empty() → 지운다</li>
 *   <li>{@code "homeStationId": 19} → Optional.of(19) → 바꾼다</li>
 * </ul>
 * record 대신 필드 + setter 클래스로 둔 이유: Jackson은 JSON에 없는 항목의 setter를 부르지 않아 필드가 null로 남고,
 * 명시한 null은 Optional.empty()로 넣는다. 생성자(record)로 받으면 없는 항목도 값이 채워질 수 있어 구분이 흐려진다.
 */
@Getter
@Setter
@NoArgsConstructor
@Schema(description = "내 정보 수정 요청 (보낸 항목만 바꾼다)")
public class UpdateMyInfoRequest {

	@Schema(description = "이름 (앞뒤 공백은 지운다). 지울 수 없다", example = "박대리", maxLength = User.NAME_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "이름을 입력하세요.")
	@Size(max = User.NAME_MAX_LENGTH, message = "이름은 " + User.NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	private String name;

	@Schema(implementation = Long.class, description = "집 근처역 ID (역 검색 결과의 stationId). null이면 지운다",
		example = "19", nullable = true)
	private Optional<Long> homeStationId;

	/** 집 주소는 지우기가 따로 없다 (homeStationId: null로 집을 지운다). 보내면 근처역을 지우고 주소로 바꾼다 */
	@Schema(description = "집 도로명 주소 (주소 검색 결과의 roadAddress). homeAddressKey와 함께 보낸다. "
		+ "보내면 근처역은 지운다. homeStationId와 함께 보낼 수 없다", example = "서울특별시 동작구 동작대로 12-5",
		maxLength = User.OFFICE_ADDRESS_MAX_LENGTH)
	@Size(max = User.OFFICE_ADDRESS_MAX_LENGTH, message = "집 주소는 " + User.OFFICE_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	private String homeRoadAddress;

	@Schema(description = "집 주소 식별값 (주소 검색 결과의 addressKey). homeRoadAddress와 함께 보낸다",
		example = "1159010700-115903005007-0-12-5")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	private String homeAddressKey;

	@Schema(description = "못 먹는 음식 코드 (전체를 보낸다). 빈 목록이면 지운다", example = "[\"SEAFOOD\", \"PORK\"]")
	private List<@NotNull(message = "못 먹는 음식에 빈 값이 있습니다.") DietTag> dietTags;

	@Schema(implementation = String.class, description = "못 먹는 음식 직접 입력. null이나 빈 문자열이면 지운다",
		example = "오이, 고수", nullable = true, maxLength = User.DIET_NOTE_MAX_LENGTH)
	private Optional<@Size(max = User.DIET_NOTE_MAX_LENGTH,
		message = "못 먹는 음식 직접 입력은 " + User.DIET_NOTE_MAX_LENGTH + "자 이하로 입력하세요.") String> dietNote;

	@Schema(description = "음주 여부 기본값 (true = 마셔요). 다음 회식에 참여할 때 미리 채우는 값이고, 이미 참여한 회식의 술 여부는 그대로다",
		example = "false")
	private Boolean drinks;

	/**
	 * 회사는 지우기가 없어서(화면에 "변경"만 있다) Optional이 아닌 String으로 받는다: 없거나 null이면 그대로, 값이 있으면 바꾼다.
	 */
	@Schema(description = "회사 도로명 주소 (주소 검색 결과의 roadAddress, officeAddressKey와 함께). 다음 회식에서 미리 채우는 값이고, "
		+ "이미 참여한 회식의 회사는 그대로다. 지울 수 없다", example = "서울특별시 강남구 테헤란로 152", maxLength = User.OFFICE_ADDRESS_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회사 주소를 입력하세요.")
	@Size(max = User.OFFICE_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + User.OFFICE_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	private String officeRoadAddress;

	@Schema(description = "회사 주소 식별값 (주소 검색 결과의 addressKey). officeRoadAddress와 함께 보낸다", example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	private String officeAddressKey;
}
