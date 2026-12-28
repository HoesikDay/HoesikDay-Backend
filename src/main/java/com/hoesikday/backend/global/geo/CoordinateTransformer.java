package com.hoesikday.backend.global.geo;

import com.hoesikday.backend.address.client.UtmkPoint;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 행안부 UTM-K(EPSG:5179) → 위도·경도(EPSG:4326) 변환.
 * 변환 공식을 직접 구현하는 대신 이미 쓰고 있는 PostGIS의 ST_Transform 사용, 주소를 저장할 때 DB 왕복 한 번 발생
 */
@Component
@RequiredArgsConstructor
public class CoordinateTransformer {

	private static final int UTM_K = 5179;

	private static final String SQL = """
		SELECT ST_Y(p), ST_X(p)
		FROM (SELECT ST_Transform(ST_SetSRID(ST_MakePoint(?, ?), %d), %d) AS p) t
		""".formatted(UTM_K, GeoPoints.WGS84);

	private final JdbcTemplate jdbcTemplate;

	public Point toWgs84(UtmkPoint point) {
		return jdbcTemplate.queryForObject(SQL,
			(rs, rowNum) -> GeoPoints.of(rs.getDouble(1), rs.getDouble(2)), point.x(), point.y());
	}
}
