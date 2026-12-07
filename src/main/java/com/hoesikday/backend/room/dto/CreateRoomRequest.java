package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.address.client.BuildingKey;
import jakarta.validation.constraints.Pattern;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;

/**
 * 회식 만들기 요청. 날짜·장소 후보는 날짜·장소 이슈에서 추가한다.
 * 회사는 주소 검색 결과의 roadAddress와 addressKey를 함께 받고, 서버가 addressKey로 좌표를 조회한다.
 */
@Schema(description = "회식 만들기 요청")
public record CreateRoomRequest(
	@Schema(description = "회식 종류", example = "OFFICIAL")
	@NotNull(message = "회식 종류를 고르세요.")
	RoomType type,

	@Schema(description = "회식 이름 (앞뒤 공백은 지운다)", example = "12월 팀 회식", maxLength = Room.TITLE_MAX_LENGTH)
	@NotBlank(message = "회식 이름을 입력하세요.")
	@Size(max = Room.TITLE_MAX_LENGTH, message = "회식 이름은 " + Room.TITLE_MAX_LENGTH + "자 이하로 입력하세요.")
	String title,

	@Schema(description = "회사 도로명 주소 (주소 검색 결과의 roadAddress)", example = "서울특별시 강남구 테헤란로 152",
		maxLength = 200)
	@NotBlank(message = "회사 주소를 입력하세요.")
	@Size(max = 200, message = "회사 주소는 200자 이하여야 합니다.")
	String officeRoadAddress,

	@Schema(description = "회사 주소 식별값 (주소 검색 결과의 addressKey). 서버가 이 값으로 좌표를 조회한다", example = "1168010100-116803122010-0-152-0")
	@NotBlank(message = "주소를 검색해서 고르세요.")
	@Pattern(regexp = BuildingKey.REGEX, message = "주소 식별값 형식이 올바르지 않습니다. 주소 검색 결과의 addressKey를 보내세요.")
	String officeAddressKey,

	@Schema(description = "시작 시간 (HH:mm)", example = "19:00", type = "string", pattern = "HH:mm")
	@NotNull(message = "시작 시간을 고르세요.")
	LocalTime startTime,

	@Schema(description = "예상 소요 시간", example = "TWO_HOURS")
	@NotNull(message = "소요 시간을 고르세요.")
	RoomDuration duration,

	@Schema(description = "1인당 예산 (원, 공식 회식만). 없으면 null. 번개 회식이면 무시한다", example = "40000",
		nullable = true)
	@Positive(message = "예산은 0보다 커야 합니다.")
	@Max(value = 10_000_000, message = "예산은 1,000만 원 이하로 입력하세요.")
	Integer budgetPerPerson,

	@Schema(description = "방장이 이 회식에서 술을 마시는지. 없으면 내 정보의 음주 여부를 쓴다. 내 정보의 음주 여부는 바꾸지 않는다",
		example = "true", nullable = true)
	Boolean drinks
) {
}
