package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.service.LocatedAddress;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomDuration;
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
 * Optional 필드: null이면 유지, Optional.empty()면 삭제 (JSON에서 안 보낸 것과 null을 보낸 것의 구분).
 * record로 바꾸면 이 구분이 깨질 수 있어 setter 클래스로 유지
 */
@Getter
@Setter
@NoArgsConstructor
@Schema(description = "회식 설정 변경 요청 (보낸 항목만 변경)")
public class UpdateRoomRequest {

	@Schema(description = "회식 이름", example = "12월 팀 송년회", maxLength = Room.TITLE_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회식 이름을 입력하세요.")
	@Size(max = Room.TITLE_MAX_LENGTH, message = "회식 이름은 " + Room.TITLE_MAX_LENGTH + "자 이하로 입력하세요.")
	private String title;

	@Schema(description = "회식 회사 도로명 주소 (주소 검색 결과의 roadAddress)", example = "서울특별시 강남구 테헤란로 28",
		maxLength = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH)
	@Pattern(regexp = ".*\\S.*", message = "회사 주소를 입력하세요.")
	@Size(max = LocatedAddress.ROAD_ADDRESS_MAX_LENGTH,
		message = "회사 주소는 " + LocatedAddress.ROAD_ADDRESS_MAX_LENGTH + "자 이하여야 합니다.")
	private String officeRoadAddress;

	@Schema(description = "회식 회사 주소 식별값 (주소 검색 결과의 addressKey), officeRoadAddress와 함께 전송", example = "1168010100-116803122010-0-152-0")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	private String officeAddressKey;

	@Schema(description = "시작 시간 (HH:mm)", example = "19:30", type = "string", pattern = "HH:mm")
	private LocalTime startTime;

	@Schema(description = "예상 소요 시간", example = "THREE_HOURS")
	private RoomDuration duration;

	@Schema(implementation = Integer.class, description = "1인당 예산 (원, 공식 회식만), null이면 삭제",
		example = "50000", nullable = true)
	private Optional<@Positive(message = "예산은 0보다 커야 합니다.")
		@Max(value = 10_000_000, message = "예산은 1,000만 원 이하로 입력하세요.") Integer> budgetPerPerson;

	@Schema(description = "\"안 돼요\" 익명 여부 (공식 회식만)",
		example = "true")
	private Boolean anonymous;
}
