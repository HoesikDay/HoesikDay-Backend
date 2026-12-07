package com.hoesikday.backend.global.geo;

import com.hoesikday.backend.address.client.UtmkPoint;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 좌표계 변환: 행안부 UTM-K(EPSG:5179) → 위도·경도(WGS84, EPSG:4326).
 * <p>
 * 변환 공식(횡메르카토르 역변환)을 직접 짜지 않고 PostGIS의 ST_Transform을 쓴다. PostGIS는 이미 쓰고 있고,
 * 좌표계 정의(spatial_ref_sys의 5179)가 들어 있어 검증된 결과를 준다. 대가는 DB 왕복 한 번(주소를 저장할 때만)이다.
 * 실제 확인: 테헤란로 152 (959031.86, 1944629.89) → (37.50002, 127.03651), 강남파이낸스센터 위치와 맞다.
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
