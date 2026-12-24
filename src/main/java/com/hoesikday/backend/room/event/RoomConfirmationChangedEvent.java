package com.hoesikday.backend.room.event;

/** 회식 확정 변경 이벤트 (푸시 알림용). actorUserId는 확정·취소한 사람으로, 알림 대상에서 제외 */
public record RoomConfirmationChangedEvent(Long roomId, Long actorUserId, Change change) {

	public enum Change {
		CONFIRMED,
		CHANGED,
		CANCELED
	}
}
