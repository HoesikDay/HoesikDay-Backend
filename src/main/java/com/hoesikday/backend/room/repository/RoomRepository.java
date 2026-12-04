package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

	/**
	 * 초대 코드를 이미 쓰고 있는지. 삭제한 회식도 포함한다: Room의 {@code @SQLRestriction}은 삭제한 회식을 빼지만,
	 * 코드 유니크 제약은 삭제한 회식에도 걸리므로 네이티브 쿼리로 확인한다.
	 */
	@Query(value = "SELECT EXISTS (SELECT 1 FROM rooms WHERE code = :code)", nativeQuery = true)
	boolean existsByCodeIncludingDeleted(@Param("code") String code);
}
