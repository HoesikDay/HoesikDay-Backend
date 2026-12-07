package com.hoesikday.backend.support;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 음식점·지하철역 테스트 데이터를 넣는다. 좌표는 실제 위치 근처 값이다.
 * 회식 회사(강남 테헤란로 152, {@link FakeJusoCoordConfiguration})는 (37.50002, 127.03651)이다.
 */
public final class PlaceFixtures {

	private PlaceFixtures() {
	}

	/** 서울 역을 넣고 ID를 돌려준다 */
	public static long station(JdbcTemplate jdbcTemplate, String name, String line, double latitude,
		double longitude) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO subway_stations (name, line, region, location)
			VALUES (?, ?, 'SEOUL', ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)
			RETURNING id""", Long.class, name, line, longitude, latitude);
	}

	/** 영업 중인 음식점을 넣고 ID를 돌려준다 */
	public static long restaurant(JdbcTemplate jdbcTemplate, String name, String category, String roadAddress,
		double latitude, double longitude) {
		return jdbcTemplate.queryForObject("""
			INSERT INTO restaurants (license_no, display_name, category, road_address, location, created_at, updated_at)
			VALUES (gen_random_uuid()::text, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, now(), now())
			RETURNING id""", Long.class, name, category, roadAddress, longitude, latitude);
	}

	/** 음식점을 폐업 처리한다 (적재 때 원본에서 빠진 가게) */
	public static void close(JdbcTemplate jdbcTemplate, long restaurantId) {
		jdbcTemplate.update("UPDATE restaurants SET closed_at = now() WHERE id = ?", restaurantId);
	}
}
