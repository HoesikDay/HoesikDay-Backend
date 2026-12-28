package com.hoesikday.backend.room.entity;

/** 회식 참석 여부, 날짜 투표와는 별개의 값. DB 컬럼이 VARCHAR(10)이라 상수 이름은 10자 이하 */
public enum AttendanceStatus {
	/** 참여 시 기본값 */
	YES,
	/** 미사용, 저장된 값이 있으면 참석으로 처리 */
	MAYBE,
	/** 불참 */
	NO
}
