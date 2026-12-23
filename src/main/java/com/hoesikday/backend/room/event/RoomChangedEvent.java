package com.hoesikday.backend.room.event;

/**
 * 회식방 변경 이벤트 (실시간 전송용). leftUserId는 나가기일 때만 존재.
 * 바뀌기 전 데이터를 다시 조회하거나 롤백된 요청을 알리지 않도록, RoomEventHub는 커밋된 뒤에만 처리
 */
public record RoomChangedEvent(Long roomId, RoomEventType type, Long leftUserId) {

	public static RoomChangedEvent of(Long roomId, RoomEventType type) {
		return new RoomChangedEvent(roomId, type, null);
	}

	public static RoomChangedEvent memberLeft(Long roomId, Long userId) {
		return new RoomChangedEvent(roomId, RoomEventType.MEMBERS_CHANGED, userId);
	}
}
