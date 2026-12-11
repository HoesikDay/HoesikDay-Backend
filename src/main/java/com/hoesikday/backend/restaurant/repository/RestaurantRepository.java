package com.hoesikday.backend.restaurant.repository;

import com.hoesikday.backend.restaurant.entity.Restaurant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

	/**
	 * page CTE(이번 페이지의 가게, distance 포함)에 가게마다 가장 가까운 역을 붙여 {@link RestaurantSearchRow}로 돌려준다.
	 * 음식점 검색과 동네 음식점 목록이 같은 모양으로 답하도록 함께 쓴다.
	 * <p>
	 * 가까운 역은 이번 페이지만 고른 뒤에 계산한다. 결과 전체(수천 건)에 역 찾기를 돌리지 않기 위해서다.
	 * 역은 같은 이름·지역 묶음의 대표 역 ID(가장 작은 ID, 역 검색의 stationId와 같다)로 돌려준다.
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
	 * 이름에 검색어가 들어간 영업 중인 음식점을 기준 좌표에서 가까운 순으로 한 페이지 찾고, 가게마다 가장 가까운 역을 붙인다.
	 * <p>
	 * <ul>
	 *   <li>{@code ILIKE}는 trigram 인덱스(idx_restaurants_display_name_trgm)를 탄다. pattern은 %·_·\를 이스케이프한 값이다</li>
	 *   <li>거리순 정렬 {@code <->}은 지구 위 실제 거리(미터) 기준이다. 기준 좌표가 null이면(예전 회식) 거리가 모두 null이라
	 *       이름순으로 정렬된다</li>
	 *   <li>가까운 역은 이번 페이지만 고른 뒤에 붙인다 ({@link #SELECT_PAGE_WITH_NEAREST_STATION})</li>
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
		""" + SELECT_PAGE_WITH_NEAREST_STATION, nativeQuery = true)
	List<RestaurantSearchRow> searchNear(@Param("pattern") String pattern, @Param("latitude") Double latitude,
		@Param("longitude") Double longitude, @Param("stationMaxMeters") double stationMaxMeters,
		@Param("limit") int limit, @Param("offset") int offset);

	/**
	 * {@link #searchNear}와 같지만, 두 글자 이하 검색어용이다. 정렬을 {@code location <-> 기준 좌표}(KNN)로 한다.
	 * <p>
	 * 두 글자 이하는 trigram(3글자 조각)이 나오지 않아 이름 인덱스를 못 타고 가게 전체를 읽는다.
	 * KNN 정렬이면 위치 인덱스(idx_restaurants_location)로 가까운 가게부터 읽다가 한 페이지가 차면 멈춘다
	 * (곱창: 약 99,000행 → 약 3,200행). 이름이 맞는 가게가 적다고 보이면 PostgreSQL이 전체 읽기를 고르는데,
	 * 그때도 지금과 같은 계획이라 더 느려지지 않는다. 인덱스를 강제하면 결과가 없는 검색어가 인덱스를 끝까지 훑어 더 느리다.
	 * <p>
	 * 기준 좌표가 꼭 있어야 한다 (없으면 {@link #searchNear}로 이름순).
	 * 세 글자 이상은 이름 인덱스가 더 빨라서(숯불갈비: 9.0ms vs 17.6ms) {@link #searchNear}를 쓴다.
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
	 * 한 역(같은 이름·지역 묶음) 둘레의 영업 중인 음식점을 역에서 가까운 순으로 한 페이지 찾고, 가게마다 가장 가까운 역을 붙인다.
	 * <ul>
	 *   <li>묶음의 어느 노선 역이든 radiusMeters 안이면 들어가고, 거리는 묶음 역 중 가장 가까운 역까지다
	 *       (강남처럼 노선마다 출구 위치가 다른 역)</li>
	 *   <li>역(묶음의 역 몇 개)에서 출발해 {@code ST_DWithin}으로 가게를 찾아 공간 인덱스(idx_restaurants_location)를 탄다.
	 *       가게마다 EXISTS로 역을 확인하면 가게 전체(약 9만 9천 곳)를 훑는다: 강남 기준 167ms → 18ms (2026-12-09 실측)</li>
	 *   <li>두 노선 역 모두 1km 안인 가게는 두 번 나오므로 가게별로 묶어 가까운 거리만 남긴다</li>
	 *   <li>category가 null이면 모든 종류다. 바인딩 타입을 알 수 없는 null이라 text로 CAST한다</li>
	 *   <li>pattern이 null이면 모든 가게, 아니면 이름 검색이다 (%·_·\를 이스케이프한 '%검색어%').
	 *       역 둘레 가게(수천 곳)를 공간 인덱스로 먼저 좁힌 뒤 거르므로 trigram 인덱스는 쓰지 않아도 된다</li>
	 *   <li>붙이는 가까운 역은 기준 역과 다를 수 있다 (기준 역 1km 끝의 가게는 옆 역이 더 가깝다)</li>
	 * </ul>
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
