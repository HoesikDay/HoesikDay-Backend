package com.hoesikday.backend.vote.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum VoteErrorCode implements ErrorCode {

	PAST_DATE(HttpStatus.BAD_REQUEST, "VOTE_400_1", "지난 날짜는 후보로 추가할 수 없습니다."),
	/** 검색한 가게(restaurantId)와 직접 입력(name·stationId·category)을 섞거나 필수 항목이 빠짐 */
	VENUE_INPUT_INVALID(HttpStatus.BAD_REQUEST, "VOTE_400_2",
		"검색한 가게(restaurantId)나 직접 입력(name, stationId, category) 중 하나로 보내세요."),
	/** 번개에서 다른 사람이 올린 장소 후보 삭제 (방장은 모두 삭제 가능) */
	NOT_CANDIDATE_OWNER(HttpStatus.FORBIDDEN, "VOTE_403_1", "내가 올린 장소 후보만 삭제할 수 있습니다."),
	DATE_OPTION_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_1", "날짜 후보를 찾을 수 없습니다."),
	VENUE_CANDIDATE_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_2", "장소 후보를 찾을 수 없습니다."),
	DUPLICATE_DATE(HttpStatus.CONFLICT, "VOTE_409_1", "이미 후보에 있는 날짜입니다."),
	NOT_ATTENDING(HttpStatus.CONFLICT, "VOTE_409_3", "불참 중에는 투표할 수 없습니다. 참석으로 바꾼 뒤 투표하세요."),
	DUPLICATE_VENUE(HttpStatus.CONFLICT, "VOTE_409_4", "이미 후보에 있는 가게입니다."),
	/**
	 * 확정 결과와 투표가 어긋나지 않도록 확정된 회식은 후보와 투표 잠금.
	 * VOTE_409_2와 VOTE_409_5는 이 잠금에 포함돼 삭제한 번호
	 */
	ROOM_CONFIRMED(HttpStatus.CONFLICT, "VOTE_409_6", "확정된 회식은 투표와 후보를 바꿀 수 없습니다. 방장이 확정을 취소한 뒤 바꾸세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
