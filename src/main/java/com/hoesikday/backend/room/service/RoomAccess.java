package com.hoesikday.backend.room.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.exception.RoomErrorCode;
import com.hoesikday.backend.room.exception.RoomException;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 회식 API의 공통 권한 확인 (참여 중이 아니면 404, 방장이 아니면 403) */
@Component
@RequiredArgsConstructor
public class RoomAccess {

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;

	/** 회식까지 함께 조회. 회식 ID만으로 회식이 있는지 알 수 없도록, 없는 회식과 참여하지 않은 회식 모두 404 */
	public RoomMember activeMember(Long roomId, Long userId) {
		Room room = roomRepository.findById(roomId)
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
		return roomMemberRepository.findByRoomAndUserId(room, userId)
			.filter(member -> !member.isLeft())
			.orElseThrow(() -> new RoomException(RoomErrorCode.ROOM_NOT_FOUND));
	}

	public static void requireHost(RoomMember member) {
		if (!member.isHost()) {
			throw new RoomException(RoomErrorCode.HOST_ONLY);
		}
	}
}
