package com.hoesikday.backend.vote.entity;

/**
 * 날짜 투표 응답 (참석 가능 여부)
 * <p>
 * DB 컬럼이 VARCHAR(5)이므로 상수 이름은 5자를 넘으면 안 된다.
 */
public enum VoteAnswer {
	/** 가능 */
	YES,
	/** 불가능 */
	NO,
	/** 미정 */
	MAYBE
}
