package com.hoesikday.backend.global.geo;

import org.locationtech.jts.geom.Point;

/**
 * 위치 값 (위도·경도 두 숫자, WGS84).
 * <p>
 * JTS Point 대신 쓰는 이유: 위치는 DB 트랜잭션 안에서 엔티티에서 꺼내고, 카카오 호출은 트랜잭션 밖에서 한다.
 * 값만 복사해 두면 트랜잭션이 끝난 뒤에도 엔티티를 건드리지 않는다. 캐시 키도 이 값으로 만든다.
 */
public record LatLng(double latitude, double longitude) {

	public static LatLng of(Point point) {
		return new LatLng(GeoPoints.latitude(point), GeoPoints.longitude(point));
	}

	/** 두 위치의 지구 위 직선거리 (미터, 하버사인) */
	public double distanceMetersTo(LatLng other) {
		return GeoPoints.distanceMeters(latitude, longitude, other.latitude, other.longitude);
	}
}
