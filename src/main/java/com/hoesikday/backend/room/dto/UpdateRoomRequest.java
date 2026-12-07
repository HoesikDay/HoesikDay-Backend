package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.Optional;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 회식 설정 변경 (방장, PATCH): 보낸 항목만 바꾸고 보내지 않은 항목은 그대로 둔다 (설정 화면에서 항목마다 "변경").
 * <p>
 * 1인 예산만 "(선택)"이라 지울 수 있어서 {@link Optional}로 받아 세 상태를 구분한다 (내 정보 수정과 같은 방식).
 * <ul>
 *   <li>항목이 없음 → 필드 null → 그대로 둔다</li>
 *   <li>{@code "budgetPerPerson": null} → Optional.empty() → 지운다</li>
 *   <li>{@code "budgetPerPerson": 50000} → Optional.of(50000) → 바꾼다</li>
 * </ul>
 * 나머지(익명 포함)는 지우기가 없어서 null이면 그대로 둔다. 회사는 officeRoadAddress와 officeAddressKey를 함께 보낸다.
 */
@Getter
@Setter
@NoArgsConstructor
@Schema(description = "회식 설정 변경 요청 (보낸 항목만 바꾼다)")
public class UpdateRoomRequest {

	@Schema(description = "회식 이름 (앞뒤 공백은 지운다). 지울 수 없다", example = "12월 팀 송년회", maxLength = Room.TITLE_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회식 이름을 입력하세요.")
	@Size(max = Room.TITLE_MAX_LENGTH, message = "회식 이름은 " + Room.TITLE_MAX_LENGTH + "자 이하로 입력하세요.")
	private String title;

	@Schema(description = "회식 회사 도로명 주소 (주소 검색 결과의 roadAddress). 초대 미리보기의 방장 회사가 바뀐다. "
		+ "이미 참여한 멤버(방장 포함)의 회사는 그대로다. 지울 수 없다", example = "서울특별시 강남구 테헤란로 28",
		maxLength = User.OFFICE_ADDRESS_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회사 주소를 입력하세요.")
	@Size(max = User.OFFICE_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + User.OFFICE_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	private String officeRoadAddress;

	@Schema(description = "회식 회사 주소 식별값 (주소 검색 결과의 addressKey). officeRoadAddress와 함께 보낸다", example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	private String officeAddressKey;

	@Schema(description = "시작 시간 (HH:mm)", example = "19:30", type = "string", pattern = "HH:mm")
	private LocalTime startTime;

	@Schema(description = "예상 소요 시간", example = "THREE_HOURS")
	private RoomDuration duration;

	@Schema(implementation = Integer.class, description = "1인당 예산 (원, 공식 회식만). null이면 지운다. 번개 회식이면 무시한다",
		example = "50000", nullable = true)
	private Optional<@Positive(message = "예산은 0보다 커야 합니다.")
		@Max(value = 10_000_000, message = "예산은 1,000만 원 이하로 입력하세요.") Integer> budgetPerPerson;

	@Schema(description = "\"안 돼요\" 익명 (공식 회식만). 켜면 날짜 투표에서 애매해요·안 돼요 이름을 숨긴다. 번개 회식이면 무시한다",
		example = "true")
	private Boolean anonymous;
}
