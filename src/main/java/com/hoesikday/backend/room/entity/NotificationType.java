package com.hoesikday.backend.room.entity;

public enum NotificationType {
	/** 확정 */
	CONFIRMED,
	/** 확정한 날짜·장소 변경 */
	CHANGED,
	/** 확정 취소 */
	CANCELED,
	/** 시작 3시간 전 */
	REMIND
}
