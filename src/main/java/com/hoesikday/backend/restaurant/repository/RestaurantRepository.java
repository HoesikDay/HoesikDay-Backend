package com.hoesikday.backend.restaurant.repository;

import com.hoesikday.backend.restaurant.entity.Restaurant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

	/**
	 * 이름에 검색어가 들어간 영업 중인 음식점을 기준 좌표에서 가까운 순으로 한 페이지 찾고, 가게마다 가장 가까운 역을 붙인다.
	 * <p>
	 * <ul>
	 *   <li>{@code ILIKE}는 trigram 인덱스(idx_restaurants_display_name_trgm)를 탄다. pattern은 %·_·\를 이스케이프한 값이다</li>
	 *   <li>거리순 정렬 {@code <->}은 지구 위 실제 거리(미터) 기준이다. 기준 좌표가 null이면(예전 회식) 거리가 모두 null이라
	 *       이름순으로 정렬된다</li>
	 *   <li>가까운 역은 page CTE로 이번 페이지만 고른 뒤에 계산한다. 검색 결과 전체(수천 건)에 역 찾기를 돌리지 않기 위해서다.
	 *       역은 같은 이름·지역 묶음의 대표 역 ID(가장 작은 ID, 역 검색의 stationId와 같다)로 돌려준다</li>
	 *   <li>폐업 처리된 가게(closed_at)는 네이티브 쿼리라 @SQLRestriction이 적용되지 않으므로 직접 뺀다</li>
	 * </ul>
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
		ORDER BY page.distance NULLS LAST, page.display_name, page.id""", nativeQuery = true)
	List<RestaurantSearchRow> searchNear(@Param("pattern") String pattern, @Param("latitude") Double latitude,
		@Param("longitude") Double longitude, @Param("stationMaxMeters") double stationMaxMeters,
		@Param("limit") int limit, @Param("offset") int offset);

	/** 음식점 검색 결과 한 줄 (네이티브 쿼리 결과를 이름으로 받는다) */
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
