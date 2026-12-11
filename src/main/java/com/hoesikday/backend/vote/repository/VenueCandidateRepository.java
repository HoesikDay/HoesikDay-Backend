package com.hoesikday.backend.vote.repository;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.vote.dto.VenueCandidatePreviewResponse;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 장소 후보. 삭제한 후보는 VenueCandidate의 @SQLRestriction으로 모든 JPQL 조회에서 빠진다 */
public interface VenueCandidateRepository extends JpaRepository<VenueCandidate, Long> {

	/**
	 * 이 회식의 장소 후보 (삭제한 후보 제외). 가까운 역과 올린 사람(이름)을 함께 읽어 후보마다 추가 조회가 생기지 않게 한다.
	 * 음식점은 엔티티 설정상 EAGER라 따로 fetch하지 않아도 함께 읽힌다.
	 */
	@Query("""
		SELECT c FROM VenueCandidate c
		LEFT JOIN FETCH c.station
		JOIN FETCH c.addedBy a
		JOIN FETCH a.user
		WHERE c.room = :room""")
	List<VenueCandidate> findByRoom(@Param("room") Room room);

	/**
	 * 초대 미리보기용 장소 후보 (삭제한 후보 제외, 올린 순서). 이름·종류·역만 바로 DTO로 읽는다.
	 * 엔티티로 읽으면 EAGER인 음식점과 올린 사람까지 읽게 되는데, 미리보기에는 필요 없다.
	 */
	@Query("""
		SELECT new com.hoesikday.backend.vote.dto.VenueCandidatePreviewResponse(c.name, c.category, s.id, s.name)
		FROM VenueCandidate c
		LEFT JOIN c.station s
		WHERE c.room = :room
		ORDER BY c.id""")
	List<VenueCandidatePreviewResponse> findPreviewsByRoom(@Param("room") Room room);

	/**
	 * 이 회식에 후보로 올린 음식점 ID (삭제한 후보 제외). 음식점 검색 결과의 "이미 올림" 표시에 쓴다.
	 * 네이티브 쿼리라 @SQLRestriction이 적용되지 않으므로 deleted_at을 직접 거른다.
	 * FK 값만 읽으므로 폐업 처리된 음식점의 ID도 포함된다 (검색 결과에는 폐업 가게가 없어 상관없다).
	 */
	@Query(value = """
		SELECT restaurant_id FROM venue_candidates
		WHERE room_id = :roomId AND deleted_at IS NULL AND restaurant_id IS NOT NULL""", nativeQuery = true)
	Set<Long> findRestaurantIds(@Param("roomId") Long roomId);
}
