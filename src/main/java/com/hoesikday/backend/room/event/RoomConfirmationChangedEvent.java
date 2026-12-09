package com.hoesikday.backend.room.event;

/**
 * 회식 확정이 바뀌었다 (알림용). 실시간 반영({@link RoomChangedEvent})과 달리 무엇이 바뀌었는지와 바꾼 사람을 담는다.
 *
 * @param roomId      회식 ID
 * @param actorUserId 확정·취소한 사람 (알림에서 뺀다)
 * @param change      확정 / 바꾸기 / 취소
 */
public record RoomConfirmationChangedEvent(Long roomId, Long actorUserId, Change change) {

	public enum Change {
		CONFIRMED,
		CHANGED,
		CANCELED
	}
}
