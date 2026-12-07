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
	 * 이 회식의 모든 날짜 응답 (한 번의 쿼리). 투표 현황은 후보·멤버마다 따로 조회하지 않고 이것을 메모리에서 나눠 센다.
	 * 삭제한 후보의 응답이나 나간 멤버의 응답이 섞여 있을 수 있으므로, 쓰는 쪽에서 지금 후보·지금 멤버로 거른다.
	 */
	@Query("SELECT v FROM DateVote v WHERE v.dateOption.room = :room")
	List<DateVote> findByRoom(@Param("room") Room room);

	/** 이 후보에 응답한 멤버 ID (미응답 멤버를 고를 때 쓴다) */
	@Query("SELECT v.roomMember.id FROM DateVote v WHERE v.dateOption = :option")
	List<Long> findVoterIds(@Param("option") DateOption option);

	/**
	 * 응답을 저장하거나 바꾼다 (PostgreSQL upsert, 한 문장).
	 * "있으면 바꾸고 없으면 넣는다"를 조회 → 저장 두 단계로 하면, 버튼을 연달아 눌러 요청이 동시에 오면 둘 다 "없음"으로 보고
	 * INSERT해 PK 충돌(500)이 난다. ON CONFLICT는 DB가 한 번에 처리하므로 동시에 와도 마지막 응답이 남는다.
	 */
	@Modifying
	@Query(value = """
		INSERT INTO date_votes (date_option_id, room_member_id, answer, updated_at)
		VALUES (:optionId, :memberId, :answer, :now)
		ON CONFLICT (date_option_id, room_member_id)
		DO UPDATE SET answer = EXCLUDED.answer, updated_at = EXCLUDED.updated_at""", nativeQuery = true)
	void upsert(@Param("optionId") Long optionId, @Param("memberId") Long memberId, @Param("answer") String answer,
		@Param("now") LocalDateTime now);

	/** 이 멤버의 모든 날짜 응답을 지운다 (회식방에서 나갈 때). 한 문장의 DELETE라 응답 수와 상관없이 쿼리 한 번이다 */
	@Modifying
	@Query("DELETE FROM DateVote v WHERE v.roomMember.id = :memberId")
	void deleteByRoomMemberId(@Param("memberId") Long memberId);

	/** 이 후보의 내 응답을 지운다. 응답이 없어도 오류 없이 넘어간다 (같은 취소를 두 번 보내도 결과가 같다) */
	@Modifying
	@Query("DELETE FROM DateVote v WHERE v.dateOption = :option AND v.roomMember = :member")
	void deleteVote(@Param("option") DateOption option, @Param("member") RoomMember member);
}
