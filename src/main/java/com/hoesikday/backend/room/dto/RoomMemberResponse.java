package com.hoesikday.backend.room.dto;

import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.user.dto.DietTagResponse;
import com.hoesikday.backend.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 모든 참여자가 똑같이 받으므로 집(주소·근처역)과 회사는 추가 금지 */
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

	@Schema(description = "참석 여부 (기본값 true, false면 불참)", example = "true")
	boolean attending,

	@Schema(description = "이 회식에서의 음주 여부", example = "false")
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
			member.isAttending(),
			member.isDrinks(),
			user.getDietTags().stream().map(DietTagResponse::of).toList(),
			user.getDietNote(),
			user.getId().equals(myUserId));
	}
}
