package com.hoesikday.backend.transit.repository;

import com.hoesikday.backend.transit.entity.StationRegion;
import com.hoesikday.backend.transit.entity.SubwayStation;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubwayStationRepository extends JpaRepository<SubwayStation, Long> {

	/**
	 * 이름이 정규식에 맞는 역 (대소문자 무시). 정규식은 {@link com.hoesikday.backend.global.text.HangulSearchPattern}이
	 * 초성·덜 친 마지막 글자까지 찾도록 만들고, 사용자가 입력한 기호는 이스케이프한다.
	 * 역은 수백 개라 인덱스 없이 전부 읽어도 빠르다 (한글 정규식은 trigram 인덱스를 못 탄다).
	 */
	@Query(value = "SELECT * FROM subway_stations WHERE name ~* :regex", nativeQuery = true)
	List<SubwayStation> findByNameMatching(@Param("regex") String regex);

	/** 이름·지역이 같은 역들 (호선만 다른 같은 역, 강남 = 2호선 + 신분당선) */
	List<SubwayStation> findByNameAndRegion(String name, StationRegion region);

	/**
	 * 좌표에서 가장 가까운 역 (maxMeters 안에서). 거리는 지구 위 실제 거리(미터)다.
	 * <p>
	 * {@code <->}는 GIST 인덱스(idx_subway_stations_location)를 타는 거리순 정렬이라 역 전체를 계산하지 않는다.
	 * ST_DWithin으로 먼저 범위를 줄여, 수도권 밖 주소에서 수백 km 떨어진 역이 나오지 않게 한다.
	 * ST_MakePoint는 (경도, 위도) 순서다.
	 */
	@Query(value = """
		SELECT * FROM subway_stations
		WHERE ST_DWithin(location, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography, :maxMeters)
		ORDER BY location <-> ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography, id
		LIMIT 1""", nativeQuery = true)
	Optional<SubwayStation> findNearest(@Param("latitude") double latitude, @Param("longitude") double longitude,
		@Param("maxMeters") double maxMeters);
}
