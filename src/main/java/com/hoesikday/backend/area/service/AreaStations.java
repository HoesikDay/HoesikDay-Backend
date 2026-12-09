package com.hoesikday.backend.area.service;

import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 추천 동네 후보가 될 역 묶음 (가게가 충분한 역)을 메모리에 둔다.
 * <ul>
 *   <li>역마다 {@link #RADIUS_METERS} 안의 영업 중인 가게를 세고, 묶음(이름·지역이 같은 역)에서 가장 많은 값이
 *       {@link #MIN_RESTAURANTS} 이상인 묶음만 둔다. 가게가 거의 없는 역을 추천하면 "이 동네 가게 보기"가 비기 때문이다</li>
 *   <li>전체 역을 한 번 세는 데 0.5~0.6초(2026-12-09 실측, 가게 약 9만 9천 곳)라 요청마다 세지 않고 서버가 뜰 때 한 번 센다.
 *       음식점을 다시 적재하면 서버를 다시 켜야 반영된다 ({@link com.hoesikday.backend.transit.service.SubwayGraph}와 같다)</li>
 *   <li>음식점 데이터는 서울만 있어 경기·인천 역은 모두 빠진다. 서울 역 306개 중 300개가 남는다</li>
 * </ul>
 */
@Slf4j
@Component
public class AreaStations {

	/** 동네 범위: 역에서 이 거리 안 (미터). 동네 가게 목록과 같다 */
	public static final double RADIUS_METERS = 1_000;

	/** 추천할 수 있는 역의 최소 가게 수 */
	static final int MIN_RESTAURANTS = 100;

	/**
	 * 역마다 가게 수를 센 뒤 묶음으로 합친다. 묶음의 가게 수는 노선별 역 중 가장 큰 값이다 (합치면 겹치는 가게를 두 번 센다).
	 * 역마다의 count는 공간 인덱스(idx_restaurants_location)를 탄다.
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

	/** 다시 읽을 때 통째로 바꾼다 */
	private volatile List<Area> areas = List.of();

	public AreaStations(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void onReady() {
		reload();
	}

	/** DB의 역·음식점으로 다시 센다 (서버 시작 시, 테스트에서 데이터를 넣은 뒤) */
	public void reload() {
		List<Area> loaded = new ArrayList<>();
		jdbcTemplate.query(SQL, rs -> {
			loaded.add(new Area(rs.getLong("id"), rs.getString("name")));
		}, RADIUS_METERS, MIN_RESTAURANTS);
		areas = List.copyOf(loaded);
		log.info("추천 동네 후보 역을 읽었습니다: {}개 (역 {}m 안 가게 {}곳 이상)", loaded.size(), (int) RADIUS_METERS,
			MIN_RESTAURANTS);
	}

	/** 추천 후보 역 묶음 (대표 역 ID 순) */
	public List<Area> all() {
		return areas;
	}

	/**
	 * 추천 후보 역 묶음
	 *
	 * @param stationId 대표 역 ID (가장 작은 ID, 역 검색의 stationId와 같다)
	 * @param name      역 이름 ("역"을 뗀 이름)
	 */
	public record Area(long stationId, String name) {
	}
}
