package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.event.RoomMemberLeftEvent;
import com.hoesikday.backend.vote.repository.DateVoteRepository;
import com.hoesikday.backend.vote.repository.VenueVoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 나간 멤버의 날짜·장소 투표 삭제, 올린 후보는 다른 사람이 투표했을 수 있어 유지 */
@Component
@RequiredArgsConstructor
public class VoteCleaner {

	private final DateVoteRepository dateVoteRepository;
	private final VenueVoteRepository venueVoteRepository;

	/** @EventListener라 나가기와 같은 트랜잭션에서 실행 */
	@EventListener
	public void onMemberLeft(RoomMemberLeftEvent event) {
		dateVoteRepository.deleteByRoomMemberId(event.roomMemberId());
		venueVoteRepository.deleteByRoomMemberId(event.roomMemberId());
	}
}
