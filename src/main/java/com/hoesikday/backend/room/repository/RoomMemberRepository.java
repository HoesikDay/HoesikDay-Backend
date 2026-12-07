package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomMemberRepository extends JpaRepository<RoomMember, Long> {

	/** 이 회식의 참여 기록 (나간 사람 포함). (room_id, user_id) 유니크라 하나뿐이다 */
	Optional<RoomMember> findByRoomAndUserId(Room room, Long userId);

	/** 지금 참여 중인 인원 (나간 사람 제외) */
	long countByRoomAndLeftAtIsNull(Room room);

	/**
	 * 내가 참여 중인 회식들의 내 참여 기록 (홈 목록). 나간 회식과 삭제한 회식은 뺀다.
	 * 목록에 쓰는 회식·확정 날짜·확정 장소를 한 번에 가져와, 회식마다 쿼리가 더 나가지 않게 한다.
	 * 삭제 조건은 Room의 @SQLRestriction이 join에도 붙지만, 목록에서 빠지는 이유가 쿼리에 보이도록 적어 둔다.
	 */
	@Query("""
		SELECT m FROM RoomMember m
		JOIN FETCH m.room r
		LEFT JOIN FETCH r.confirmedDateOption
		LEFT JOIN FETCH r.confirmedVenue
		WHERE m.user.id = :userId AND m.leftAt IS NULL AND r.deletedAt IS NULL""")
	List<RoomMember> findMyActiveMemberships(@Param("userId") Long userId);

	/** 이 회식에 지금 참여 중인 사람들 (회식 상세의 멤버 목록). 이름·못 먹는 음식을 쓰므로 사용자도 같이 가져온다 */
	@Query("""
		SELECT m FROM RoomMember m
		JOIN FETCH m.user
		WHERE m.room = :room AND m.leftAt IS NULL""")
	List<RoomMember> findActiveMembersWithUser(@Param("room") Room room);
}
