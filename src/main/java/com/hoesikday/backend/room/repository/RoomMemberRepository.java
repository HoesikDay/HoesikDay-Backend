package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomMemberRepository extends JpaRepository<RoomMember, Long> {

	/** 이 회식의 참여 기록 (나간 사람 포함). (room_id, user_id) 유니크라 하나뿐이다 */
	Optional<RoomMember> findByRoomAndUserId(Room room, Long userId);

	/** 지금 참여 중인 인원 (나간 사람 제외) */
	long countByRoomAndLeftAtIsNull(Room room);
}
