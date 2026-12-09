package com.hoesikday.backend.user.event;

/**
 * 내 정보를 바꿨다. 이름·못 먹는 음식은 회식 상세의 멤버 목록에, 집은 이동 시간·추천 동네에 쓰이므로
 * 회식방 쪽({@link com.hoesikday.backend.room.realtime.MyInfoChangedRelay})이 받아 내가 참여 중인 회식방마다 알린다.
 * 사용자 서비스가 회식방을 직접 알지 않게 이벤트로 나눈다.
 *
 * @param userId 바꾼 사용자 ID
 */
public record MyInfoChangedEvent(Long userId) {
}
