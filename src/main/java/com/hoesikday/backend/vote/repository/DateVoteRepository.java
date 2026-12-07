package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.vote.entity.DateVote;
import com.hoesikday.backend.vote.entity.DateVoteId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DateVoteRepository extends JpaRepository<DateVote, DateVoteId> {

	/**
	 * 이 회식의 모든 날짜 응답 (한 번의 쿼리). 투표 현황은 후보·멤버마다 따로 조회하지 않고 이것을 메모리에서 나눠 센다.
	 * 삭제한 후보의 응답이나 나간 멤버의 응답이 섞여 있을 수 있으므로, 쓰는 쪽에서 지금 후보·지금 멤버로 거른다.
	 */
	@Query("SELECT v FROM DateVote v WHERE v.dateOption.room = :room")
	List<DateVote> findByRoom(@Param("room") Room room);
}
