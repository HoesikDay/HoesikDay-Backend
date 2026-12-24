package com.hoesikday.backend.restaurant.repository;

import com.hoesikday.backend.restaurant.entity.Restaurant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

	/**
	 * page CTE(이번 페이지의 가게)에 가장 가까운 역을 붙이는 공통 쿼리.
	 * 결과 전체에 역 찾기를 돌리지 않도록 페이지를 고른 뒤 계산. 역은 같은 이름·지역 묶음의 대표 역 ID
	 */
	String SELECT_PAGE_WITH_NEAREST_STATION = """
		SELECT page.id AS id, page.display_name AS name, page.category AS category, page.road_address AS roadAddress,
		       page.distance AS distanceMeters, station.id AS stationId, station.name AS stationName
		FROM page
		LEFT JOIN LATERAL (
		  SELECT (SELECT min(g.id) FROM subway_stations g WHERE g.name = s.name AND g.region = s.region) AS id, s.name
		  FROM subway_stations s
		  WHERE ST_DWithin(s.location, page.location, :stationMaxMeters)
		  ORDER BY s.location <-> page.location, s.id
		  LIMIT 1
		) station ON true
		ORDER BY page.distance NULLS LAST, page.display_name, page.id""";

	/**
	 * 이름에 검색어가 들어간 가게를 기준 좌표에서 가까운 순으로 조회, 기준 좌표가 null이면(예전 회식) 이름순.
	 * ILIKE는 trigram 인덱스를 타며, pattern은 %·_·\를 이스케이프한 값.
	 * 네이티브 쿼리라 @SQLRestriction이 적용되지 않아 폐업 가게는 직접 제외
	 */
	@Query(value = """
		WITH page AS (
		  SELECT r.id, r.display_name, r.category, r.road_address, r.location,
		         ST_Distance(r.location, ST_SetSRID(ST_MakePoint(CAST(:longitude AS double precision),
		           CAST(:latitude AS double precision)), 4326)::geography) AS distance
		  FROM restaurants r
		  WHERE r.closed_at IS NULL AND r.display_name ILIKE :pattern ESCAPE '\\'
		  ORDER BY distance NULLS LAST, r.display_name, r.id
		  LIMIT :limit OFFSET :offset
		)
		""" + SELECT_PAGE_WITH_NEAREST_STATION, nativeQuery = true)
	List<RestaurantSearchRow> searchNear(@Param("pattern") String pattern, @Param("latitude") Double latitude,
		@Param("longitude") Double longitude, @Param("stationMaxMeters") double stationMaxMeters,
		@Param("limit") int limit, @Param("offset") int offset);

	/**
	 * 두 글자 이하 검색어용. trigram 인덱스를 못 타므로 KNN 정렬로 위치 인덱스를 가까운 가게부터 읽고 한 페이지가 차면 중단.
	 * 이름이 맞는 가게가 적으면 PostgreSQL이 전체 읽기를 선택하며, 인덱스를 강제하면 결과가 없는 검색어가 더 느림.
	 * 기준 좌표 필수. 세 글자 이상은 이름 인덱스가 더 빨라 searchNear 사용
	 */
	@Query(value = """
		WITH page AS (
		  SELECT r.id, r.display_name, r.category, r.road_address, r.location,
		         ST_Distance(r.location, ST_SetSRID(ST_MakePoint(CAST(:longitude AS double precision),
		           CAST(:latitude AS double precision)), 4326)::geography) AS distance
		  FROM restaurants r
		  WHERE r.closed_at IS NULL AND r.display_name ILIKE :pattern ESCAPE '\\'
		  ORDER BY r.location <-> ST_SetSRID(ST_MakePoint(CAST(:longitude AS double precision),
		           CAST(:latitude AS double precision)), 4326)::geography, r.display_name, r.id
		  LIMIT :limit OFFSET :offset
		)
		""" + SELECT_PAGE_WITH_NEAREST_STATION, nativeQuery = true)
	List<RestaurantSearchRow> searchNearByDistanceIndex(@Param("pattern") String pattern,
		@Param("latitude") double latitude, @Param("longitude") double longitude,
		@Param("stationMaxMeters") double stationMaxMeters, @Param("limit") int limit, @Param("offset") int offset);

	/**
	 * 역 묶음에서 radiusMeters 안의 가게를 가까운 순으로 조회, 거리는 묶음 역 중 가장 가까운 역 기준.
	 * 공간 인덱스를 타도록 역에서 출발해 ST_DWithin으로 검색 (가게마다 EXISTS로 확인하면 가게 전체를 읽음).
	 * 여러 노선 역에 겹친 가게는 가까운 거리만 유지, 붙이는 가까운 역은 기준 역과 다를 수 있음.
	 * category와 pattern이 null이면 조건 없음. null은 바인딩 타입을 알 수 없어 text로 CAST
	 */
	@Query(value = """
		WITH area AS (
		  SELECT s.location
		  FROM subway_stations s
		  JOIN subway_stations base ON base.name = s.name AND base.region = s.region
		  WHERE base.id = :stationId
		), page AS (
		  SELECT r.id, r.display_name, r.category, r.road_address, r.location,
		         min(ST_Distance(r.location, a.location)) AS distance
		  FROM area a
		  JOIN restaurants r ON ST_DWithin(r.location, a.location, :radiusMeters)
		  WHERE r.closed_at IS NULL
		    AND (CAST(:category AS text) IS NULL OR r.category = CAST(:category AS text))
		    AND (CAST(:pattern AS text) IS NULL OR r.display_name ILIKE CAST(:pattern AS text) ESCAPE '\\')
		  GROUP BY r.id
		  ORDER BY distance, r.display_name, r.id
		  LIMIT :limit OFFSET :offset
		)
		""" + SELECT_PAGE_WITH_NEAREST_STATION, nativeQuery = true)
	List<RestaurantSearchRow> findAroundStation(@Param("stationId") long stationId,
		@Param("radiusMeters") double radiusMeters, @Param("category") String category,
		@Param("pattern") String pattern, @Param("stationMaxMeters") double stationMaxMeters, @Param("limit") int limit, @Param("offset") int offset);

	interface RestaurantSearchRow {

		Long getId();

		String getName();

		String getCategory();

		String getRoadAddress();

		/** 기준 좌표가 없으면 null */
		Double getDistanceMeters();

		/** 근처에 역이 없으면 null */
		Long getStationId();

		String getStationName();
	}
}
