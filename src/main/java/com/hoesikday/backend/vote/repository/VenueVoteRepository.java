package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import com.hoesikday.backend.vote.entity.VenueVote;
import com.hoesikday.backend.vote.entity.VenueVoteId;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VenueVoteRepository extends JpaRepository<VenueVote, VenueVoteId> {

	/**
	 * 회식의 모든 투표(후보 ID, 멤버 ID)를 한 번에 조회.
	 * 삭제한 후보나 나간·불참 멤버의 표가 섞일 수 있어, 사용하는 쪽에서 제외
	 */
	@Query("SELECT v.id FROM VenueVote v WHERE v.venueCandidate.room = :room")
	List<VenueVoteId> findIdsByRoom(@Param("room") Room room);

	/** 이미 투표했으면 유지. 동시 요청의 PK 충돌(500)을 막기 위해 ON CONFLICT DO NOTHING 한 문장으로 처리 */
	@Modifying
	@Query(value = """
		INSERT INTO venue_votes (venue_candidate_id, room_member_id, created_at)
		VALUES (:candidateId, :memberId, :now)
		ON CONFLICT (venue_candidate_id, room_member_id) DO NOTHING""", nativeQuery = true)
	void insertIfAbsent(@Param("candidateId") Long candidateId, @Param("memberId") Long memberId,
		@Param("now") LocalDateTime now);

	/** 표가 없어도 오류 없음 */
	@Modifying
	@Query("DELETE FROM VenueVote v WHERE v.venueCandidate = :candidate AND v.roomMember = :member")
	void deleteVote(@Param("candidate") VenueCandidate candidate, @Param("member") RoomMember member);

	/** 회식방에서 나갈 때 사용 */
	@Modifying
	@Query("DELETE FROM VenueVote v WHERE v.roomMember.id = :memberId")
	void deleteByRoomMemberId(@Param("memberId") Long memberId);
}
