package com.hoesikday.backend.vote.exception;

import com.hoesikday.backend.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum VoteErrorCode implements ErrorCode {

	PAST_DATE(HttpStatus.BAD_REQUEST, "VOTE_400_1", "지난 날짜는 후보로 추가할 수 없습니다."),
	/** 장소 후보는 검색한 가게(restaurantId)와 직접 입력(name·stationId·category) 중 하나로만 올린다 */
	VENUE_INPUT_INVALID(HttpStatus.BAD_REQUEST, "VOTE_400_2",
		"검색한 가게(restaurantId)나 직접 입력(name, stationId, category) 중 하나로 보내세요."),
	/** 번개에서 남이 올린 장소 후보를 지우려 함 (방장은 모두 지울 수 있다) */
	NOT_CANDIDATE_OWNER(HttpStatus.FORBIDDEN, "VOTE_403_1", "내가 올린 장소 후보만 삭제할 수 있습니다."),
	DATE_OPTION_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_1", "날짜 후보를 찾을 수 없습니다."),
	VENUE_CANDIDATE_NOT_FOUND(HttpStatus.NOT_FOUND, "VOTE_404_2", "장소 후보를 찾을 수 없습니다."),
	DUPLICATE_DATE(HttpStatus.CONFLICT, "VOTE_409_1", "이미 후보에 있는 날짜입니다."),
	NOT_ATTENDING(HttpStatus.CONFLICT, "VOTE_409_3", "불참 중에는 투표할 수 없습니다. 참석으로 바꾼 뒤 투표하세요."),
	DUPLICATE_VENUE(HttpStatus.CONFLICT, "VOTE_409_4", "이미 후보에 있는 가게입니다."),
	/**
	 * 확정된 회식에서 날짜·장소 후보를 추가·삭제하거나 투표하려 함. 확정 결과와 투표가 어긋나지 않게 잠근다.
	 * (확정된 날짜·장소를 지우지 못하게 하던 VOTE_409_2·VOTE_409_5는 이 잠금에 포함돼 없앴다)
	 */
	ROOM_CONFIRMED(HttpStatus.CONFLICT, "VOTE_409_6", "확정된 회식은 투표와 후보를 바꿀 수 없습니다. 방장이 확정을 취소한 뒤 바꾸세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
