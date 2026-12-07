package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.event.RoomMemberLeftEvent;
import com.hoesikday.backend.vote.repository.DateVoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 회식방에서 나간 멤버의 날짜 투표를 지운다 (다시 참여하면 투표는 처음부터 한다). 추가한 날짜 후보는 지우지 않는다 */
@Component
@RequiredArgsConstructor
public class DateVoteCleaner {

	private final DateVoteRepository dateVoteRepository;

	/** 나가기 트랜잭션 안에서 바로 실행된다 (@EventListener는 이벤트를 보낸 쪽과 같은 스레드·트랜잭션에서 동작) */
	@EventListener
	public void onMemberLeft(RoomMemberLeftEvent event) {
		dateVoteRepository.deleteByRoomMemberId(event.roomMemberId());
	}
}
