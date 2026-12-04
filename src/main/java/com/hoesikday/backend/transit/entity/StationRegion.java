package com.hoesikday.backend.transit.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 지하철역 지역 (역사 도로명주소의 시·도)
 * <p>
 * 이름이 같은 다른 역을 구분하는 데 쓴다 (예: 양평역 5호선은 서울, 경의중앙선은 경기).
 * DB에는 enum 이름(코드)이 저장되고, 화면에는 {@link #label}을 보여준다.
 */
@Getter
@RequiredArgsConstructor
public enum StationRegion {
	/** 서울 */
	SEOUL("서울"),
	/** 경기 */
	GYEONGGI("경기"),
	/** 인천 */
	INCHEON("인천");

	/** 화면 표시용 한글 이름 */
	private final String label;
}
