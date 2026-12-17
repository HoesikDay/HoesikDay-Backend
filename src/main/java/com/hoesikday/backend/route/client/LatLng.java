package com.hoesikday.backend.route.client;

import com.hoesikday.backend.global.geo.GeoPoints;
import org.locationtech.jts.geom.Point;

/**
 * 가는 길의 출발·도착 위치 (위도·경도 두 숫자).
 * <p>
 * JTS Point를 넘기지 않는 이유: 위치는 DB 트랜잭션 안에서 엔티티에서 꺼내고, 카카오 호출은 트랜잭션 밖에서 한다.
 * 값만 복사해 두면 트랜잭션이 끝난 뒤에도 엔티티를 건드리지 않는다. 캐시 키도 이 값으로 만든다.
 */
public record LatLng(double latitude, double longitude) {

	public static LatLng of(Point point) {
		return new LatLng(GeoPoints.latitude(point), GeoPoints.longitude(point));
	}

	public double distanceMetersTo(double otherLatitude, double otherLongitude) {
		return GeoPoints.distanceMeters(latitude, longitude, otherLatitude, otherLongitude);
	}
}
