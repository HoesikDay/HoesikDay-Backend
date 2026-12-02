package com.hoesikday.backend.room.entity;

/**
 * 회식 참여 여부
 * <p>
 * DB 컬럼이 VARCHAR(10)이므로 상수 이름은 10자를 넘으면 안 된다.
 */
public enum AttendanceStatus {
	/** 돼요 */
	YES,
	/** 애매해요 */
	MAYBE,
	/** 안돼요 */
	NO
}
