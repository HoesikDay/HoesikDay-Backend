package com.hoesikday.backend.address.service;

import com.hoesikday.backend.global.geo.GeoPoints;
import org.locationtech.jts.geom.Point;

/**
 * 좌표 캐시에 넣는 값: 위도·경도 두 숫자.
 * <p>
 * JTS Point를 그대로 넣지 않는 이유: Point는 값을 바꿀 수 있는 객체라 여러 요청이 같은 객체를 나눠 쓰면 위험하고,
 * 나중에 Redis로 옮길 때 JSON으로 바꾸기도 어렵다. 꺼낼 때마다 새 Point를 만든다.
 */
public record CachedLocation(double latitude, double longitude) {

	static CachedLocation of(Point point) {
		return new CachedLocation(GeoPoints.latitude(point), GeoPoints.longitude(point));
	}

	Point toPoint() {
		return GeoPoints.of(latitude, longitude);
	}
}
