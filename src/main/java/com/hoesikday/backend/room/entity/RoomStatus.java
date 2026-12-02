package com.hoesikday.backend.room.entity;

/**
 * 회식 상태
 * <p>
 * DB 컬럼이 VARCHAR(10)이므로 상수 이름은 10자를 넘으면 안 된다.
 */
public enum RoomStatus {
	/** 투표중 */
	VOTING,
	/** 진행중 */
	ONGOING,
	/** 완료 */
	COMPLETED
}
