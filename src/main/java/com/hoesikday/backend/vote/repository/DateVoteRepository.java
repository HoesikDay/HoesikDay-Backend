package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.vote.entity.DateOption;
import com.hoesikday.backend.vote.entity.DateVote;
import com.hoesikday.backend.vote.entity.DateVoteId;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DateVoteRepository extends JpaRepository<DateVote, DateVoteId> {

	/**
	 * 후보·멤버마다 조회하지 않도록 회식의 모든 응답을 한 번에 조회.
	 * 삭제한 후보나 나간 멤버의 응답이 섞일 수 있어, 사용하는 쪽에서 제외
	 */
	@Query("SELECT v FROM DateVote v WHERE v.dateOption.room = :room")
	List<DateVote> findByRoom(@Param("room") Room room);

	/** 미응답 멤버 조회용 */
	@Query("SELECT v.roomMember.id FROM DateVote v WHERE v.dateOption = :option")
	List<Long> findVoterIds(@Param("option") DateOption option);

	/**
	 * 조회 후 저장하면 동시 요청이 모두 INSERT를 시도해 PK 충돌(500)이 나므로, ON CONFLICT 한 문장으로 처리.
	 * 동시에 와도 마지막 응답이 저장됨
	 */
	@Modifying
	@Query(value = """
		INSERT INTO date_votes (date_option_id, room_member_id, answer, updated_at)
		VALUES (:optionId, :memberId, :answer, :now)
		ON CONFLICT (date_option_id, room_member_id)
		DO UPDATE SET answer = EXCLUDED.answer, updated_at = EXCLUDED.updated_at""", nativeQuery = true)
	void upsert(@Param("optionId") Long optionId, @Param("memberId") Long memberId, @Param("answer") String answer,
		@Param("now") LocalDateTime now);

	/** 회식방에서 나갈 때 사용. 한 문장의 DELETE라 응답 수와 상관없이 쿼리 1번 */
	@Modifying
	@Query("DELETE FROM DateVote v WHERE v.roomMember.id = :memberId")
	void deleteByRoomMemberId(@Param("memberId") Long memberId);

	/** 응답이 없어도 오류 없음 */
	@Modifying
	@Query("DELETE FROM DateVote v WHERE v.dateOption = :option AND v.roomMember = :member")
	void deleteVote(@Param("option") DateOption option, @Param("member") RoomMember member);
}
