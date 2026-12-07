package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.room.entity.AttendanceStatus;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.user.dto.DietTagResponse;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 회식 상세의 멤버 한 명. 같은 회식의 모든 참여자가 똑같이 받는다.
 * 그래서 집(주소·근처역)과 회사는 절대 넣지 않는다. 본인의 집은 {@link MyRoomMemberResponse}에만 있다.
 */
@Schema(description = "회식 멤버 (집·회사 정보 없음)")
public record RoomMemberResponse(
	@Schema(description = "참여 ID", example = "3")
	Long memberId,

	@Schema(description = "이름", example = "이과장")
	String name,

	@Schema(description = "방장인지", example = "false")
	boolean host,

	@Schema(description = "필수 멤버인지", example = "false")
	boolean required,

	@Schema(description = "참석 여부. 아직 응답하지 않았으면 null", example = "YES", nullable = true)
	AttendanceStatus attendance,

	@Schema(description = "이 회식에서 술을 마시는지", example = "false")
	boolean drinks,

	@Schema(description = "못 먹는 음식 (내 정보 값, 없으면 빈 목록)")
	List<DietTagResponse> dietTags,

	@Schema(description = "못 먹는 음식 직접 입력 (없으면 null)", example = "오이", nullable = true)
	String dietNote,

	@Schema(description = "나인지 (\"나\" 표시)", example = "false")
	boolean me
) {

	public static RoomMemberResponse of(RoomMember member, Long myUserId) {
		User user = member.getUser();
		return new RoomMemberResponse(
			member.getId(),
			user.getName(),
			member.isHost(),
			member.isRequired(),
			member.getStatus(),
			member.isDrinks(),
			user.getDietTags().stream().map(DietTagResponse::of).toList(),
			user.getDietNote(),
			user.getId().equals(myUserId));
	}
}
