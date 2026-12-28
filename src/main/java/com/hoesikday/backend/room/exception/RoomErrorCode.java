package com.hoesikday.backend.room.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RoomErrorCode implements ErrorCode {

	REQUIRED_ONLY_OFFICIAL(HttpStatus.BAD_REQUEST, "ROOM_400_1", "필수 멤버는 공식 회식에서만 정할 수 있습니다."),
	CONFIRM_PAST_DATE(HttpStatus.BAD_REQUEST, "ROOM_400_2", "지난 날짜로는 확정할 수 없습니다."),
	ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "ROOM_404", "회식을 찾을 수 없습니다."),
	MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "ROOM_404_1", "회식 멤버를 찾을 수 없습니다."),
	HOST_CANNOT_LEAVE(HttpStatus.FORBIDDEN, "ROOM_403_1", "방장은 회식에서 나갈 수 없습니다. 회식을 삭제하세요."),
	HOST_ONLY(HttpStatus.FORBIDDEN, "ROOM_403_2", "방장만 할 수 있습니다."),
	ALREADY_JOINED(HttpStatus.CONFLICT, "ROOM_409", "이미 참여한 회식입니다."),
	CONFIRMATION_CLOSED(HttpStatus.CONFLICT, "ROOM_409_1", "지난 회식의 확정은 바꾸거나 취소할 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
