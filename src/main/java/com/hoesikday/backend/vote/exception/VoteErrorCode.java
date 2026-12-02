package com.hoesikday.backend.vote.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum VoteErrorCode implements ErrorCode {

	DATE_OPTION_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_1", "날짜 후보를 찾을 수 없습니다."),
	VENUE_CANDIDATE_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_2", "장소 후보를 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
