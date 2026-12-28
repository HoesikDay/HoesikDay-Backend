package com.hoesikday.backend.room.realtime;

import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.event.RoomChangedEvent;
import com.hoesikday.backend.room.event.RoomEventType;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.user.event.MyInfoChangedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 내 정보가 바뀌면 참여 중인 회식방마다 MEMBERS_CHANGED 발행.
 * 내 정보 수정 트랜잭션 안에서 실행, 실제 전송은 RoomEventHub가 커밋 뒤에 처리
 */
@Component
@RequiredArgsConstructor
public class MyInfoChangedRelay {

	private final RoomMemberRepository roomMemberRepository;
	private final ApplicationEventPublisher eventPublisher;

	@EventListener
	public void onMyInfoChanged(MyInfoChangedEvent event) {
		for (RoomMember membership : roomMemberRepository.findMyActiveMemberships(event.userId())) {
			eventPublisher.publishEvent(
				RoomChangedEvent.of(membership.getRoom().getId(), RoomEventType.MEMBERS_CHANGED));
		}
	}
}
