package com.hoesikday.backend.room.event;

/**
 * 회식방에서 나갔다 (나가기 확인창: "나가면 투표와 내 정보가 이 회식에서 사라져요").
 * <p>
 * 투표를 가진 쪽(날짜 투표, 나중에 장소 투표)이 이 이벤트를 받아 각자 지운다.
 * 회식 서비스가 투표 저장소를 직접 알지 않아도 되고, 투표 종류가 늘어도 회식 쪽 코드는 그대로다.
 * 나가기와 같은 트랜잭션 안에서 처리되므로, 투표 삭제가 실패하면 나가기도 함께 취소된다.
 *
 * @param roomMemberId 나간 참여 기록 ID
 */
public record RoomMemberLeftEvent(Long roomMemberId) {
}
