package com.hoesikday.backend.room.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hoesikday.backend.address.AddressAreas;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.vote.entity.DateOption;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 초대 미리보기. 초대 링크로 들어온 사람이 참여하기 전에 보는 회식 정보다.
 * 토큰 없이 볼 수 있으므로 멤버 목록·회식 ID·집 정보는 넣지 않는다 (회식 ID는 이미 참여한 사람에게만 준다).
 */
@Schema(description = "초대 미리보기 (참여 전에 보는 회식 정보, 멤버 목록 없음)")
public record InvitePreviewResponse(
	@Schema(description = "회식 이름", example = "오늘 성수 번개 🍺")
	String title,

	@Schema(description = "회식 종류", example = "FLASH")
	RoomType type,

	@Schema(description = "방장 이름 (\"박대리님이 초대했어요\")", example = "박대리")
	String hostName,

	@Schema(description = "방장이 회식을 만들 때 입력한 회사 도로명 주소. 처음 쓰는 사람의 회사 기본값이고, "
		+ "내 정보 회사와 같은지(\"초대한 사람과 같은/다른 회사예요\") 비교할 때 쓴다", example = "서울특별시 강남구 테헤란로 28")
	String hostOfficeRoadAddress,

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

	@Schema(description = "확정된 장소 이름. 확정 전이거나 우리 DB에 없는 장소면 null", example = "성수 수제맥주 펍", nullable = true)
	String confirmedPlaceName,

	@Schema(description = "이미 참여했는지. 토큰을 보냈을 때만 true/false, 토큰이 없으면 null", example = "false", nullable = true)
	Boolean alreadyJoined,

	@Schema(description = "회식 ID. 이미 참여한 사람에게만 준다 (참여 화면을 건너뛰고 회식방으로 보낼 때 쓴다). 아니면 null",
		example = "12", nullable = true)
	Long roomId
) {

	/**
	 * @param memberCount 지금 참여 중인 인원
	 * @param alreadyJoined 토큰이 없으면 null
	 */
	public static InvitePreviewResponse of(Room room, long memberCount, Boolean alreadyJoined) {
		LocalTime start = room.getTimeStart();
		RoomDuration duration = room.getDuration();
		DateOption confirmedDate = room.getConfirmedDateOption();
		VenueCandidate confirmedVenue = room.getConfirmedVenue();
		return new InvitePreviewResponse(
			room.getTitle(),
			room.getType(),
			room.getHost().getName(),
			room.getOfficeRoadAddress(),
			AddressAreas.of(room.getOfficeRoadAddress()),
			start,
			start == null ? null : start.plusMinutes(duration.getMinutes()),
			duration,
			duration.getLabel(),
			memberCount,
			confirmedDate == null ? null : confirmedDate.getDate(),
			confirmedVenue == null || confirmedVenue.getRestaurant() == null
				? null : confirmedVenue.getRestaurant().getDisplayName(),
			alreadyJoined,
			Boolean.TRUE.equals(alreadyJoined) ? room.getId() : null);
	}
}
