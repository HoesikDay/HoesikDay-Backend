package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

	/** 삭제한 회식은 제외 (@SQLRestriction) */
	Optional<Room> findByCode(String code);

	/** 삭제한 회식 포함. 코드 유니크 제약은 삭제한 회식에도 걸리므로, @SQLRestriction이 없는 네이티브 쿼리로 확인 */
	@Query(value = "SELECT EXISTS (SELECT 1 FROM rooms WHERE code = :code)", nativeQuery = true)
	boolean existsByCodeIncludingDeleted(@Param("code") String code);

	/**
	 * 기간 안에 확정됐고 아직 리마인드하지 않은 회식, 삭제한 회식은 제외 (@SQLRestriction).
	 * 알림에 쓰는 확정 날짜·장소도 함께 조회
	 */
	@Query("""
		SELECT r FROM Room r
		JOIN FETCH r.confirmedDateOption d
		JOIN FETCH r.confirmedVenue
		WHERE r.remindedAt IS NULL AND d.date BETWEEN :from AND :to""")
	List<Room> findConfirmedNotReminded(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/** 리마인드할 회식을 고르는 동안 한 서버만 진행. 다른 서버가 고르는 중이면 false, 트랜잭션이 끝나면 자동 해제 */
	@Query(value = "SELECT pg_try_advisory_xact_lock(hashtext('room_remind'))", nativeQuery = true)
	boolean tryLockForRemind();
}
