package com.hoesikday.backend.transit.repository;

import com.hoesikday.backend.transit.entity.StationRegion;
import com.hoesikday.backend.transit.entity.SubwayStation;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubwayStationRepository extends JpaRepository<SubwayStation, Long> {

	/**
	 * HangulSearchPattern이 만든 정규식으로 검색 (초성, 입력 중인 마지막 글자 포함).
	 * 한글 정규식은 trigram 인덱스를 못 타지만, 역은 수백 개라 전부 읽어도 충분
	 */
	@Query(value = "SELECT * FROM subway_stations WHERE name ~* :regex", nativeQuery = true)
	List<SubwayStation> findByNameMatching(@Param("regex") String regex);

	/** 호선만 다른 같은 역 (강남 = 2호선 + 신분당선) */
	List<SubwayStation> findByNameAndRegion(String name, StationRegion region);

	/**
	 * maxMeters 안에서 가장 가까운 역. <->는 GIST 인덱스를 타는 거리순 정렬.
	 * ST_DWithin은 수도권 밖 주소에서 먼 역이 나오지 않게 하는 용도, ST_MakePoint는 (경도, 위도) 순서
	 */
	@Query(value = """
		SELECT * FROM subway_stations
		WHERE ST_DWithin(location, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography, :maxMeters)
		ORDER BY location <-> ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography, id
		LIMIT 1""", nativeQuery = true)
	Optional<SubwayStation> findNearest(@Param("latitude") double latitude, @Param("longitude") double longitude,
		@Param("maxMeters") double maxMeters);

	/**
	 * 사용자별 집 주소에서 가장 가까운 역의 대표 역 (같은 이름·지역 묶음에서 가장 작은 ID), findNearest와 같은 기준.
	 * 사람 수만큼 조회하지 않도록 한 번에 처리. 집 주소가 없거나 maxMeters 안에 역이 없으면 결과에서 제외
	 */
	@Query(value = """
		SELECT u.id AS "userId",
			(SELECT min(g.id) FROM subway_stations g WHERE g.name = n.name AND g.region = n.region) AS "stationId"
		FROM users u
		CROSS JOIN LATERAL (
			SELECT s.name, s.region FROM subway_stations s
			WHERE ST_DWithin(s.location, u.home_location, :maxMeters)
			ORDER BY s.location <-> u.home_location, s.id
			LIMIT 1) n
		WHERE u.id IN (:userIds)""", nativeQuery = true)
	List<HomeStation> findNearestToHomes(@Param("userIds") Collection<Long> userIds,
		@Param("maxMeters") double maxMeters);

	interface HomeStation {

		Long getUserId();

		Long getStationId();
	}
}
