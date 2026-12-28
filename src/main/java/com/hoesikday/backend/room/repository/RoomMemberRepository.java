package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomMemberRepository extends JpaRepository<RoomMember, Long> {

	/** 나간 사람 포함. (room_id, user_id) 유니크라 최대 한 건 */
	Optional<RoomMember> findByRoomAndUserId(Room room, Long userId);

	long countByRoomAndLeftAtIsNull(Room room);

	/**
	 * 내가 참여 중인 회식 목록, 나간 회식과 삭제한 회식은 제외.
	 * 회식마다 쿼리가 나가지 않도록 회식·확정 날짜·확정 장소를 함께 조회.
	 * 삭제 조건은 @SQLRestriction으로도 적용되지만, 쿼리에서 보이도록 명시
	 */
	@Query("""
		SELECT m FROM RoomMember m
		JOIN FETCH m.room r
		LEFT JOIN FETCH r.confirmedDateOption
		LEFT JOIN FETCH r.confirmedVenue
		WHERE m.user.id = :userId AND m.leftAt IS NULL AND r.deletedAt IS NULL""")
	List<RoomMember> findMyActiveMemberships(@Param("userId") Long userId);

	/** 참여 중인 멤버 목록. 이름·못 먹는 음식을 쓰므로 사용자도 함께 조회 */
	@Query("""
		SELECT m FROM RoomMember m
		JOIN FETCH m.user
		WHERE m.room = :room AND m.leftAt IS NULL""")
	List<RoomMember> findActiveMembersWithUser(@Param("room") Room room);

	/** 이동 시간용. 멤버마다 추가 조회가 생기지 않도록 집 근처역도 함께 조회 */
	@Query("""
		SELECT m FROM RoomMember m
		JOIN FETCH m.user u
		LEFT JOIN FETCH u.homeStation
		WHERE m.room = :room AND m.leftAt IS NULL""")
	List<RoomMember> findActiveMembersWithHome(@Param("room") Room room);
}
