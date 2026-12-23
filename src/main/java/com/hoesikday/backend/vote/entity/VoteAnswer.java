package com.hoesikday.backend.vote.entity;

/** DB 컬럼이 VARCHAR(5)라 상수 이름은 5자 이하 */
public enum VoteAnswer {
	/** 돼요 */
	YES,
	/** 안 돼요 */
	NO,
	/** 애매해요 */
	MAYBE
}
