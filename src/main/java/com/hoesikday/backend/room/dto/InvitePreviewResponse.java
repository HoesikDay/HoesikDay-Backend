package com.hoesikday.backend.room.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hoesikday.backend.address.AddressAreas;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.vote.dto.VenueCandidatePreviewResponse;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** 토큰 없이 볼 수 있어 멤버 목록·집 정보·투표자·표 수는 제외, 회식 ID는 이미 참여한 사람에게만 응답 */
@Schema(description = "초대 미리보기 (참여 전에 보는 회식 정보, 멤버 목록 없음)")
public record InvitePreviewResponse(
	@Schema(description = "회식 이름", example = "오늘 성수 번개 🍺")
	String title,

	@Schema(description = "회식 종류", example = "FLASH")
	RoomType type,

	@Schema(description = "방장 이름 (\"박대리님이 초대했어요\")", example = "박대리")
	String hostName,

	@Schema(description = "방장 회사 도로명 주소 (처음 쓰는 사람의 회사 기본값, 내 정보 회사와의 비교용)", example = "서울특별시 강남구 테헤란로 28")
	String hostOfficeRoadAddress,

	@Schema(description = "방장 회사의 주소 식별값 (참여 요청의 officeAddressKey로 전송), null이면 주소 재검색 필요", example = "1168010100-116803122010-0-28-0", nullable = true)
	String hostOfficeAddressKey,

	@Schema(description = "방장 회사의 짧은 지역 이름 (\"서울 강남구 출발\")", example = "서울 강남구")
	String hostOfficeArea,

	@Schema(description = "시작 시간 (HH:mm)", example = "19:30", type = "string", pattern = "HH:mm")
	@JsonFormat(pattern = "HH:mm")
	LocalTime startTime,

	@Schema(description = "끝나는 시간 (HH:mm, 시작 + 소요 시간. 2차까지는 4시간으로 계산)", example = "22:30", type = "string",
		pattern = "HH:mm")
	@JsonFormat(pattern = "HH:mm")
	LocalTime endTime,

	@Schema(description = "예상 소요 시간", example = "THREE_HOURS")
	RoomDuration duration,

	@Schema(description = "예상 소요 시간 이름", example = "3시간")
	String durationLabel,

	@Schema(description = "지금 참여 중인 인원 (나간 사람 제외)", example = "5")
	long memberCount,

	@Schema(description = "확정된 날짜. 확정 전이면 null", example = "2026-11-26", nullable = true)
	LocalDate confirmedDate,

	@Schema(description = "확정된 장소 이름 (검색한 가게·직접 입력 모두). 확정 전이면 null", example = "성수 수제맥주 펍", nullable = true)
	String confirmedPlaceName,

	@ArraySchema(arraySchema = @Schema(description = "날짜 후보 (날짜순), 확정됐거나 후보가 없으면 빈 목록"),
		schema = @Schema(type = "string", format = "date", example = "2026-12-18"))
	List<LocalDate> dateOptions,

	@ArraySchema(arraySchema = @Schema(description = "장소 후보 (올린 순서), 확정됐거나 후보가 없으면 빈 목록"))
	List<VenueCandidatePreviewResponse> venueCandidates,

	@Schema(description = "이미 참여했는지, 토큰이 없으면 null", example = "false", nullable = true)
	Boolean alreadyJoined,

	@Schema(description = "회식 ID, 참여 중이 아니면 null",
		example = "12", nullable = true)
	Long roomId
) {

	/** 확정된 회식이면 dateOptions와 venueCandidates는 빈 목록, 토큰이 없으면 alreadyJoined는 null */
	public static InvitePreviewResponse of(Room room, long memberCount, List<LocalDate> dateOptions,
		List<VenueCandidatePreviewResponse> venueCandidates, Boolean alreadyJoined) {
		return new InvitePreviewResponse(
			room.getTitle(),
			room.getType(),
			room.getHost().getName(),
			room.getOfficeRoadAddress(),
			room.getOfficeAddressKey(),
			AddressAreas.of(room.getOfficeRoadAddress()),
			room.getTimeStart(),
			room.endTime(),
			room.getDuration(),
			room.getDuration().getLabel(),
			memberCount,
			room.confirmedDate(),
			room.confirmedPlaceName(),
			List.copyOf(dateOptions),
			List.copyOf(venueCandidates),
			alreadyJoined,
			Boolean.TRUE.equals(alreadyJoined) ? room.getId() : null);
	}
}
