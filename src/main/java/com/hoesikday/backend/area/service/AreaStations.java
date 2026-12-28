package com.hoesikday.backend.area.service;

import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 추천 동네 후보 역 묶음. 가게가 거의 없는 역을 추천하지 않도록 1km 안의 가게 수가 충분한 역만 보관.
 * 전체 역을 세는 데 0.5~0.6초가 걸려 서버 시작 시 한 번만 계산, 음식점을 다시 적재하면 재시작 필요.
 * 음식점 데이터가 서울만 있어 경기·인천 역은 제외
 */
@Slf4j
@Component
public class AreaStations {

	/** 동네 범위 (미터), 동네 가게 목록과 같은 기준 */
	public static final double RADIUS_METERS = 1_000;

	/** 추천할 수 있는 최소 가게 수 */
	static final int MIN_RESTAURANTS = 100;

	/**
	 * 합치면 겹치는 가게를 두 번 세므로, 묶음의 가게 수는 노선별 역 중 가장 큰 값 사용.
	 * 역마다의 count는 공간 인덱스(idx_restaurants_location) 사용
	 */
	private static final String SQL = """
		WITH counted AS (
		  SELECT s.id, s.name, s.region,
		         (SELECT count(*) FROM restaurants r
		          WHERE r.closed_at IS NULL AND ST_DWithin(r.location, s.location, ?)) AS restaurants
		  FROM subway_stations s
		)
		SELECT min(id) AS id, name
		FROM counted
		GROUP BY name, region
		HAVING max(restaurants) >= ?
		ORDER BY min(id)""";

	private final JdbcTemplate jdbcTemplate;

	/** 다시 계산할 때 목록 전체 교체 */
	private volatile List<Area> areas = List.of();

	public AreaStations(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void onReady() {
		reload();
	}

	/** 서버 시작 시, 테스트에서 데이터를 넣은 뒤 실행 */
	public void reload() {
		List<Area> loaded = new ArrayList<>();
		jdbcTemplate.query(SQL, rs -> {
			loaded.add(new Area(rs.getLong("id"), rs.getString("name")));
		}, RADIUS_METERS, MIN_RESTAURANTS);
		areas = List.copyOf(loaded);
		log.info("추천 동네 후보 역을 읽었습니다: {}개 (역 {}m 안 가게 {}곳 이상)", loaded.size(), (int) RADIUS_METERS,
			MIN_RESTAURANTS);
	}

	/** 대표 역 ID 순 */
	public List<Area> all() {
		return areas;
	}

	/** stationId는 묶음에서 가장 작은 ID (역 검색의 stationId와 동일), name은 "역"을 뗀 이름 */
	public record Area(long stationId, String name) {
	}
}
