package com.hoesikday.backend.global.geo;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

/**
 * 위도·경도로 좌표(Point)를 만든다.
 * <p>
 * JTS·PostGIS의 Point는 (x = 경도, y = 위도) 순서라 위도·경도를 바꿔 넣기 쉽다. 좌표는 여기서만 만들어 순서를 한 곳에서 지킨다.
 * SRID 4326(WGS84)은 역·음식점·집·회사 좌표 컬럼 {@code geography(Point, 4326)}과 같다.
 */
public final class GeoPoints {

	/** WGS84 (위도·경도) */
	public static final int WGS84 = 4326;

	private static final double EARTH_RADIUS_METERS = 6_371_000;

	private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), WGS84);

	private GeoPoints() {
	}

	/** @throws IllegalArgumentException 위도·경도 범위를 벗어남 */
	public static Point of(double latitude, double longitude) {
		if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
			throw new IllegalArgumentException("위도·경도 범위를 벗어났습니다: (%s, %s)".formatted(latitude, longitude));
		}
		return FACTORY.createPoint(new Coordinate(longitude, latitude));
	}

	public static double latitude(Point point) {
		return point.getY();
	}

	public static double longitude(Point point) {
		return point.getX();
	}

	/** 하버사인 공식으로 두 위도·경도 사이 직선거리 (m) */
	public static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
		double dLat = Math.toRadians(lat2 - lat1);
		double dLng = Math.toRadians(lng2 - lng1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
			+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
		return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(a));
	}
}
