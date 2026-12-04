package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.user.entity.DietTag;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 내 정보 수정. 화면에서 한꺼번에 저장하므로 모든 항목을 보낸다 (PUT) */
@Schema(description = "내 정보 수정 요청 (모든 항목을 보낸다)")
public record UpdateMyInfoRequest(
	@Schema(description = "이름 (앞뒤 공백은 지운다)", example = "박대리", maxLength = User.NAME_MAX_LENGTH)
	@NotBlank(message = "이름을 입력하세요.")
	@Size(max = User.NAME_MAX_LENGTH, message = "이름은 " + User.NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	String name,

	@Schema(description = "집 근처역 ID (역 검색 결과의 stationId). 고르지 않으면 null", example = "19", nullable = true)
	Long homeStationId,

	@Schema(description = "못 먹는 음식 코드 (없으면 빈 목록)", example = "[\"SEAFOOD\", \"PORK\"]")
	@NotNull(message = "못 먹는 음식을 보내 주세요. 없으면 빈 목록입니다.")
	List<@NotNull(message = "못 먹는 음식에 빈 값이 있습니다.") DietTag> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력 (없으면 null 또는 빈 문자열)", example = "오이, 고수", nullable = true,
		maxLength = User.DIET_NOTE_MAX_LENGTH)
	@Size(max = User.DIET_NOTE_MAX_LENGTH,
		message = "못 먹는 음식 직접 입력은 " + User.DIET_NOTE_MAX_LENGTH + "자 이하로 입력하세요.")
	String dietNote,

	@Schema(description = "음주 여부 (true = 마셔요)", example = "true")
	@NotNull(message = "음주 여부를 보내 주세요.")
	Boolean drinks
) {
}
