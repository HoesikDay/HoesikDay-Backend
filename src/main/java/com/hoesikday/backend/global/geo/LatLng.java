package com.hoesikday.backend.global.geo;

import org.locationtech.jts.geom.Point;

/** 위도·경도 값 (WGS84). 카카오 호출은 트랜잭션 밖에서 하므로, 엔티티의 Point 대신 값만 복사해 사용. 캐시 키로도 사용 */
public record LatLng(double latitude, double longitude) {

	public static LatLng of(Point point) {
		return new LatLng(GeoPoints.latitude(point), GeoPoints.longitude(point));
	}

	/** 직선거리 (미터) */
	public double distanceMetersTo(LatLng other) {
		return GeoPoints.distanceMeters(latitude, longitude, other.latitude, other.longitude);
	}
}
