package com.hoesikday.backend.address.service;

import com.hoesikday.backend.global.geo.GeoPoints;
import org.locationtech.jts.geom.Point;

/** 좌표 캐시 값. Point는 변경 가능한 객체라 공유하면 위험하고 JSON 변환도 어려워 숫자로 저장 */
public record CachedLocation(double latitude, double longitude) {

	static CachedLocation of(Point point) {
		return new CachedLocation(GeoPoints.latitude(point), GeoPoints.longitude(point));
	}

	Point toPoint() {
		return GeoPoints.of(latitude, longitude);
	}
}
