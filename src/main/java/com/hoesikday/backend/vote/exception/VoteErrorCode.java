package com.hoesikday.backend.vote.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum VoteErrorCode implements ErrorCode {

	PAST_DATE(HttpStatus.BAD_REQUEST, "VOTE_400_1", "지난 날짜는 후보로 추가할 수 없습니다."),
	DATE_OPTION_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_1", "날짜 후보를 찾을 수 없습니다."),
	VENUE_CANDIDATE_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_2", "장소 후보를 찾을 수 없습니다."),
	DUPLICATE_DATE(HttpStatus.CONFLICT, "VOTE_409_1", "이미 후보에 있는 날짜입니다."),
	CONFIRMED_DATE(HttpStatus.CONFLICT, "VOTE_409_2", "확정된 날짜는 삭제할 수 없습니다."),
	NOT_ATTENDING(HttpStatus.CONFLICT, "VOTE_409_3", "불참 중에는 날짜 투표를 할 수 없습니다. 참석으로 바꾼 뒤 투표하세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
