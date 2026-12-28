package com.hoesikday.backend.user.event;

/** MyInfoChangedRelay가 받아 참여 중인 회식방마다 전달 (user가 room에 의존하지 않도록 이벤트로 분리) */
public record MyInfoChangedEvent(Long userId) {
}
