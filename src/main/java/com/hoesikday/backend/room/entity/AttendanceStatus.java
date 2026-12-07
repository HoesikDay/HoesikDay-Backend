package com.hoesikday.backend.room.entity;

/**
 * 회식 참석 여부 (room_members.status). API에서는 참석 여부를 {@code attending: true/false}로 주고받는다.
 * <p>
 * 날짜 투표의 돼요/애매해요/안 돼요와는 다른 값이다. 회식 상세의 "참석" 토글(갑작스러운 사정으로 못 갈 때 끈다)에 쓴다.
 * DB 컬럼이 VARCHAR(10)이므로 상수 이름은 10자를 넘으면 안 된다.
 */
public enum AttendanceStatus {
	/** 참석 (참여하면 기본값) */
	YES,
	/** 쓰지 않는다. 처음 설계 때 만든 값으로, 이미 저장된 값이 없어 남겨만 둔다 (참석으로 본다) */
	MAYBE,
	/** 불참 */
	NO
}
