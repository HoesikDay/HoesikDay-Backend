package com.hoesikday.backend.room.entity;

/**
 * 회식 참여자 역할
 * <p>
 * DB 컬럼이 VARCHAR(10)이므로 상수 이름은 10자를 넘으면 안 된다.
 */
public enum MemberRole {
	/** 방장 */
	HOST,
	/** 일반 참여자 */
	MEMBER
}
