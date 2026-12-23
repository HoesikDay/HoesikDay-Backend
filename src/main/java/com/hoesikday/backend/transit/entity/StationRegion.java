package com.hoesikday.backend.transit.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 역사 도로명주소의 시·도. 이름이 같은 다른 역 구분용 (양평: 5호선은 서울, 경의중앙선은 경기) */
@Getter
@RequiredArgsConstructor
public enum StationRegion {
	SEOUL("서울"),
	GYEONGGI("경기"),
	INCHEON("인천");

	private final String label;
}
