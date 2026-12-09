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
 * 내 정보가 바뀌면 내가 참여 중인 회식방마다 {@link RoomEventType#MEMBERS_CHANGED}를 알린다.
 * 내 정보 수정 트랜잭션 안에서 바로 실행되고, 실제 전송은 {@link RoomEventHub}가 커밋 뒤에 한다.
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
