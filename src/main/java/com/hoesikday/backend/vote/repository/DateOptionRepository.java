package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.vote.entity.DateOption;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 날짜 후보. 삭제한 후보는 DateOption의 @SQLRestriction으로 모든 조회에서 빠진다 */
public interface DateOptionRepository extends JpaRepository<DateOption, Long> {

	/** 이 회식의 날짜 후보 (삭제한 후보 제외) */
	List<DateOption> findByRoom(Room room);

	/** 초대 미리보기용: 이 회식의 날짜 후보 날짜만, 날짜순 (삭제한 후보 제외) */
	@Query("SELECT d.date FROM DateOption d WHERE d.room = :room ORDER BY d.date")
	List<LocalDate> findDatesByRoom(@Param("room") Room room);

	/** 이 회식에 같은 날짜 후보가 있는지 (삭제한 후보 제외: 지운 날짜는 다시 추가할 수 있다) */
	boolean existsByRoomAndDate(Room room, LocalDate date);
}
