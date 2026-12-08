package com.hoesikday.backend.room.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomProgress;
import com.hoesikday.backend.room.entity.RoomType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 회식 상세 (참여자만 본다). 멤버 목록({@link RoomMemberResponse})은 모두에게 같고 집·회사가 없다.
 * 본인의 집·회사는 {@link MyRoomMemberResponse}(me)에만 있다.
 */
@Schema(description = "회식 상세 (참여자만)")
public record RoomDetailResponse(
	@Schema(description = "회식 ID", example = "12")
	Long roomId,

	@Schema(description = "회식 이름", example = "12월 팀 송년회")
	String title,

	@Schema(description = "회식 종류", example = "OFFICIAL")
	RoomType type,

	@Schema(description = "초대 코드 (초대 링크 복사에 쓴다)", example = "K7MP3QXA")
	String code,

	@Schema(description = "내가 방장인지 (설정 아이콘, 필수 지정 버튼 표시)", example = "true")
	boolean host,

	@Schema(description = "진행 상태: PLANNING / CONFIRMED / DONE", example = "PLANNING")
	RoomProgress progress,

	@Schema(description = "진행 상태 이름", example = "진행 중")
	String progressLabel,

	@Schema(description = "시작 시간 (HH:mm)", example = "19:00", type = "string", pattern = "HH:mm")
	@JsonFormat(pattern = "HH:mm")
	LocalTime startTime,

	@Schema(description = "끝나는 시간 (HH:mm, 2차까지는 4시간으로 계산)", example = "21:30", type = "string", pattern = "HH:mm")
	@JsonFormat(pattern = "HH:mm")
	LocalTime endTime,

	@Schema(description = "예상 소요 시간", example = "TWO_HALF_HOURS")
	RoomDuration duration,

	@Schema(description = "예상 소요 시간 이름", example = "2시간 반")
	String durationLabel,

	@Schema(description = "1인당 예산 (공식 회식만, 없으면 null)", example = "50000", nullable = true)
	Integer budgetPerPerson,

	@Schema(description = "\"안 돼요\" 익명인지 (공식 회식만, 회식 설정 토글). 번개는 항상 false", example = "false")
	boolean anonymous,

	@Schema(description = "확정된 날짜. 확정 전이면 null", example = "2026-12-03", nullable = true)
	LocalDate confirmedDate,

	@Schema(description = "확정된 장소 이름 (검색한 가게·직접 입력 모두). 확정 전이면 null", example = "역삼 숯불갈비",
		nullable = true)
	String confirmedPlaceName,

	@Schema(description = "확정된 날짜 후보 ID (날짜 목록에서 확정 표시·확정하기 시트의 처음 선택에 쓴다). 확정 전이면 null",
		example = "7", nullable = true)
	Long confirmedDateOptionId,

	@Schema(description = "확정된 장소 후보 ID. 확정 전이면 null", example = "5", nullable = true)
	Long confirmedVenueCandidateId,

	@Schema(description = "확정 일시 (다시 확정했으면 마지막으로 확정한 일시). 확정 전이면 null",
		example = "2026-12-08T10:15:30", nullable = true)
	LocalDateTime confirmedAt,

	@Schema(description = "지금 참여 중인 인원", example = "6")
	int memberCount,

	@Schema(description = "멤버 목록 (방장 먼저, 그다음 참여한 순서). 집·회사 정보는 없다")
	List<RoomMemberResponse> members,

	@Schema(description = "이 회식의 내 정보 (하단 \"내 정보\" 영역, 본인 집 포함)")
	MyRoomMemberResponse me
) {

	public static RoomDetailResponse of(Room room, boolean host, RoomProgress progress,
		List<RoomMemberResponse> members, MyRoomMemberResponse me) {
		return new RoomDetailResponse(
			room.getId(),
			room.getTitle(),
			room.getType(),
			room.getCode(),
			host,
			progress,
			progress.getLabel(),
			room.getTimeStart(),
			room.endTime(),
			room.getDuration(),
			room.getDuration().getLabel(),
			room.getBudgetPerPerson(),
			room.isAnonymous(),
			room.confirmedDate(),
			room.confirmedPlaceName(),
			room.confirmedDateOptionId(),
			room.confirmedVenueCandidateId(),
			room.getConfirmedAt(),
			members.size(),
			members,
			me);
	}
}
