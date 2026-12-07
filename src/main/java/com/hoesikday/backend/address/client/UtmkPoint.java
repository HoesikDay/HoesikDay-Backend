package com.hoesikday.backend.address.client;

/**
 * 행안부 좌표제공 API가 주는 UTM-K(EPSG:5179) 좌표. 단위는 미터이고 위도·경도가 아니다.
 * 저장하기 전에 위도·경도(WGS84)로 바꿔야 한다 ({@link com.hoesikday.backend.global.geo.CoordinateTransformer}).
 *
 * @param x 동쪽 방향 (easting)
 * @param y 북쪽 방향 (northing)
 */
public record UtmkPoint(double x, double y) {
}
