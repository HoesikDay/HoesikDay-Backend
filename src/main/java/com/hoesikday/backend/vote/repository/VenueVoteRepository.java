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
	 * 이 회식의 모든 장소 투표 (후보 ID, 멤버 ID)를 한 번의 쿼리로 읽는다. 투표 현황은 이것을 메모리에서 후보별로 나눠 센다.
	 * 삭제한 후보나 나간·불참 멤버의 표가 섞여 있을 수 있으므로, 쓰는 쪽에서 지금 후보·지금 참석 멤버로 거른다.
	 */
	@Query("SELECT v.id FROM VenueVote v WHERE v.venueCandidate.room = :room")
	List<VenueVoteId> findIdsByRoom(@Param("room") Room room);

	/**
	 * 투표한다 (이미 투표했으면 그대로 둔다). 조회 → 저장 두 단계로 하면 버튼을 연달아 눌러 요청이 동시에 올 때
	 * 둘 다 "없음"으로 보고 INSERT해 PK 충돌(500)이 나므로, ON CONFLICT DO NOTHING 한 문장으로 처리한다.
	 */
	@Modifying
	@Query(value = """
		INSERT INTO venue_votes (venue_candidate_id, room_member_id, created_at)
		VALUES (:candidateId, :memberId, :now)
		ON CONFLICT (venue_candidate_id, room_member_id) DO NOTHING""", nativeQuery = true)
	void insertIfAbsent(@Param("candidateId") Long candidateId, @Param("memberId") Long memberId,
		@Param("now") LocalDateTime now);

	/** 이 후보의 내 표를 지운다. 표가 없어도 오류 없이 넘어간다 (같은 취소를 두 번 보내도 결과가 같다) */
	@Modifying
	@Query("DELETE FROM VenueVote v WHERE v.venueCandidate = :candidate AND v.roomMember = :member")
	void deleteVote(@Param("candidate") VenueCandidate candidate, @Param("member") RoomMember member);

	/** 이 멤버의 모든 장소 투표를 지운다 (회식방에서 나갈 때) */
	@Modifying
	@Query("DELETE FROM VenueVote v WHERE v.roomMember.id = :memberId")
	void deleteByRoomMemberId(@Param("memberId") Long memberId);
}
