package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.vote.dto.VenueCandidatePreviewResponse;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 삭제한 후보는 @SQLRestriction으로 모든 JPQL 조회에서 제외 */
public interface VenueCandidateRepository extends JpaRepository<VenueCandidate, Long> {

	/** 후보마다 추가 조회가 생기지 않도록 가까운 역과 올린 사람을 함께 조회. 음식점은 EAGER라 fetch 불필요 */
	@Query("""
		SELECT c FROM VenueCandidate c
		LEFT JOIN FETCH c.station
		JOIN FETCH c.addedBy a
		JOIN FETCH a.user
		WHERE c.room = :room""")
	List<VenueCandidate> findByRoom(@Param("room") Room room);

	/** 초대 미리보기용, 올린 순서. 엔티티로 읽으면 EAGER인 음식점까지 조회되므로 DTO로 바로 조회 */
	@Query("""
		SELECT new com.hoesikday.backend.vote.dto.VenueCandidatePreviewResponse(c.name, c.category, s.id, s.name)
		FROM VenueCandidate c
		LEFT JOIN c.station s
		WHERE c.room = :room
		ORDER BY c.id""")
	List<VenueCandidatePreviewResponse> findPreviewsByRoom(@Param("room") Room room);

	/**
	 * 음식점 검색 결과의 "이미 올림" 표시용.
	 * 네이티브 쿼리라 @SQLRestriction이 적용되지 않아 deleted_at을 직접 확인
	 */
	@Query(value = """
		SELECT restaurant_id FROM venue_candidates
		WHERE room_id = :roomId AND deleted_at IS NULL AND restaurant_id IS NOT NULL""", nativeQuery = true)
	Set<Long> findRestaurantIds(@Param("roomId") Long roomId);
}
