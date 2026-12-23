package com.hoesikday.backend.address.client;

/** 행안부 좌표제공 API의 UTM-K(EPSG:5179) 좌표 (미터), 저장 전 WGS84 변환 필요 */
public record UtmkPoint(double x, double y) {
}
