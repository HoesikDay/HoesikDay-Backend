package com.hoesikday.backend.room.event;

/**
 * 회식방 상태가 바뀌었다. 실시간 구독자에게 알리기 위해 상태를 바꾼 서비스가 발행한다.
 * <p>
 * 받는 쪽({@link com.hoesikday.backend.room.realtime.RoomEventHub})은 트랜잭션이 커밋된 뒤에만 처리한다.
 * 커밋 전에 보내면 화면이 다시 불렀을 때 바뀌기 전 데이터를 받고, 롤백된 요청은 알릴 것이 없기 때문이다.
 *
 * @param roomId     회식 ID
 * @param type       바뀐 종류
 * @param leftUserId 나간 사용자 ID (나가기일 때만). 그 사용자의 이 방 연결을 닫는다
 */
public record RoomChangedEvent(Long roomId, RoomEventType type, Long leftUserId) {

	public static RoomChangedEvent of(Long roomId, RoomEventType type) {
		return new RoomChangedEvent(roomId, type, null);
	}

	public static RoomChangedEvent memberLeft(Long roomId, Long userId) {
		return new RoomChangedEvent(roomId, RoomEventType.MEMBERS_CHANGED, userId);
	}
}
