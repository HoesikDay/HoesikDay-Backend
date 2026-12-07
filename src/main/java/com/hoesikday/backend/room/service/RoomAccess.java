package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회식 API의 공통 권한 확인: 지금 참여 중인지(아니면 404), 방장인지(아니면 403).
 * 회식방 API와 날짜 투표 API가 같은 규칙으로 막도록 한 곳에 둔다.
 */
@Component
@RequiredArgsConstructor
public class RoomAccess {

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;

	/**
	 * 지금 참여 중인 내 참여 기록 (회식도 함께 읽혀 있다). 회식이 없거나(삭제 포함) 참여 중이 아니면 404로 답해,
	 * 참여하지 않은 사람은 회식 ID만으로 회식이 있는지 알 수 없게 한다.
	 *
	 * @throws RoomException 404 ROOM_404
	 */
	public RoomMember activeMember(Long roomId, Long userId) {
		Room room = roomRepository.findById(roomId)
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
		return roomMemberRepository.findByRoomAndUserId(room, userId)
			.filter(member -> !member.isLeft())
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
	}

	/** @throws RoomException 방장이 아니면 403 ROOM_403_2 */
	public static void requireHost(RoomMember member) {
		if (!member.isHost()) {
			throw new RoomException(RoomErrorCode.HOST_ONLY);
		}
	}
}
