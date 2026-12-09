package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

	/** 초대 코드로 회식을 찾는다. 삭제한 회식은 찾지 않는다 (Room의 @SQLRestriction) */
	Optional<Room> findByCode(String code);

	/**
	 * 초대 코드를 이미 쓰고 있는지. 삭제한 회식도 포함한다: Room의 {@code @SQLRestriction}은 삭제한 회식을 빼지만,
	 * 코드 유니크 제약은 삭제한 회식에도 걸리므로 네이티브 쿼리로 확인한다.
	 */
	@Query(value = "SELECT EXISTS (SELECT 1 FROM rooms WHERE code = :code)", nativeQuery = true)
	boolean existsByCodeIncludingDeleted(@Param("code") String code);

	/**
	 * 확정 날짜가 기간 안이고 아직 리마인드하지 않은 회식 (시작 3시간 전 알림). 삭제한 회식은 빠진다 (@SQLRestriction).
	 * 알림 내용에 쓰는 확정 날짜·장소를 같이 가져온다.
	 */
	@Query("""
		SELECT r FROM Room r
		JOIN FETCH r.confirmedDateOption d
		JOIN FETCH r.confirmedVenue
		WHERE r.remindedAt IS NULL AND d.date BETWEEN :from AND :to""")
	List<Room> findConfirmedNotReminded(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
