package com.hoesikday.backend.room.event;

/**
 * 회식방 나가기 이벤트. 투표를 가진 쪽이 받아 삭제하므로 회식 서비스는 투표 저장소에 의존하지 않음.
 * 나가기와 같은 트랜잭션에서 처리되어, 투표 삭제가 실패하면 나가기도 함께 취소
 */
public record RoomMemberLeftEvent(Long roomMemberId) {
}
