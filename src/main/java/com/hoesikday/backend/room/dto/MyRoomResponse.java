package com.hoesikday.backend.room.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hoesikday.backend.address.AddressAreas;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomProgress;
import com.hoesikday.backend.room.entity.RoomType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 홈 목록의 회식 한 줄. 두 번째 줄은 확정 전이면 "일정 조율 중 · {officeArea} 출발", 확정 후면 "{날짜} {시작 시간} · {장소}".
 */
@Schema(description = "내 회식 목록의 회식 하나")
public record MyRoomResponse(
	@Schema(description = "회식 ID", example = "12")
	Long roomId,

	@Schema(description = "회식 이름", example = "12월 팀 송년회")
	String title,

	@Schema(description = "회식 종류", example = "OFFICIAL")
	RoomType type,

	@Schema(description = "내가 방장인지 (\"방장\" 배지)", example = "true")
	boolean host,

	@Schema(description = "진행 상태: PLANNING(진행 중, 미확정) / CONFIRMED(확정, 날짜 안 지남) / DONE(완료, 확정 날짜 지남)",
		example = "PLANNING")
	RoomProgress progress,

	@Schema(description = "진행 상태 이름", example = "진행 중")
	String progressLabel,

	@Schema(description = "**내가** 이 회식에 설정한 회사의 짧은 지역 이름 (\"서울 강남구 출발\"). 사람마다 다를 수 있다",
		example = "서울 강남구")
	String officeArea,

	@Schema(description = "시작 시간 (HH:mm)", example = "19:00", type = "string", pattern = "HH:mm")
	@JsonFormat(pattern = "HH:mm")
	LocalTime startTime,

	@Schema(description = "확정된 날짜. 확정 전이면 null", example = "2026-12-03", nullable = true)
	LocalDate confirmedDate,

	@Schema(description = "확정된 장소 이름 (검색한 가게·직접 입력 모두). 확정 전이면 null", example = "역삼 숯불갈비 본가",
		nullable = true)
	String confirmedPlaceName
) {

	/** @param me 이 회식의 내 참여 기록 */
	public static MyRoomResponse of(RoomMember me, RoomProgress progress) {
		Room room = me.getRoom();
		return new MyRoomResponse(
			room.getId(),
			room.getTitle(),
			room.getType(),
			me.isHost(),
			progress,
			progress.getLabel(),
			AddressAreas.of(me.getOfficeRoadAddress()),
			room.getTimeStart(),
			room.confirmedDate(),
			room.confirmedPlaceName());
	}
}
