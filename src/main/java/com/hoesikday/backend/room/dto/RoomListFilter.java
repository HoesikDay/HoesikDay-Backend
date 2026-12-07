package com.hoesikday.backend.room.dto;

/** 홈 목록 탭 (전체 / 내가 만든 / 초대받은) */
public enum RoomListFilter {
	/** 전체 */
	ALL,
	/** 내가 만든 (내가 방장) */
	HOSTED,
	/** 초대받은 (내가 일반 참여자) */
	INVITED
}
