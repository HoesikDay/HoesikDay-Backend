package com.hoesikday.backend.user.dto;

import com.hoesikday.backend.user.entity.DietTag;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 사용자 생성 요청: 처음 내 정보를 저장할 때(회식 참여 단계를 마칠 때 등) 내 정보 전체를 함께 받는다.
 * 이름만 필수이고, 나머지는 빠지면 기본값이다 (취향 단계는 건너뛸 수 있다).
 */
@Schema(description = "사용자 생성 요청 (내 정보 전체, 이름만 필수)")
public record CreateUserRequest(
	@Schema(description = "이름 (앞뒤 공백은 지운다)", example = "박대리", maxLength = User.NAME_MAX_LENGTH)
	@NotBlank(message = "이름을 입력하세요.")
	@Size(max = User.NAME_MAX_LENGTH, message = "이름은 " + User.NAME_MAX_LENGTH + "자 이하로 입력하세요.")
	String name,

	@Schema(description = "집 근처역 ID (역 검색 결과의 stationId). 없으면 null", example = "19", nullable = true)
	Long homeStationId,

	@Schema(description = "못 먹는 음식 코드. 빠지면 빈 목록", example = "[\"SEAFOOD\", \"PORK\"]", nullable = true)
	List<@NotNull(message = "못 먹는 음식에 빈 값이 있습니다.") DietTag> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력. 없으면 null", example = "오이, 고수", nullable = true,
		maxLength = User.DIET_NOTE_MAX_LENGTH)
	@Size(max = User.DIET_NOTE_MAX_LENGTH,
		message = "못 먹는 음식 직접 입력은 " + User.DIET_NOTE_MAX_LENGTH + "자 이하로 입력하세요.")
	String dietNote,

	@Schema(description = "음주 여부 (true = 마셔요). 빠지면 true", example = "true", nullable = true)
	Boolean drinks
) {
}
