package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.vote.entity.DateOption;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 삭제한 후보는 @SQLRestriction으로 모든 조회에서 제외 */
public interface DateOptionRepository extends JpaRepository<DateOption, Long> {

	List<DateOption> findByRoom(Room room);

	/** 초대 미리보기용, 날짜만 날짜순으로 조회 */
	@Query("SELECT d.date FROM DateOption d WHERE d.room = :room ORDER BY d.date")
	List<LocalDate> findDatesByRoom(@Param("room") Room room);

	/** 삭제한 날짜는 제외되어 다시 추가 가능 */
	boolean existsByRoomAndDate(Room room, LocalDate date);
}
