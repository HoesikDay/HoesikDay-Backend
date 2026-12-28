package com.hoesikday.backend.room.dto;

public enum RoomListFilter {
	ALL,
	/** 내가 방장인 회식 */
	HOSTED,
	/** 일반 참여자로 참여한 회식 */
	INVITED
}
