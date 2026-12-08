package com.hoesikday.backend.transit.kric;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 시각표 요일 코드 (dayCd).
 * 토요일(7)은 일부 노선에만 있고, 2호선은 평일만 있다 (2026-12 확인).
 */
@Getter
@RequiredArgsConstructor
public enum KricDayType {
	/** 평일 */
	WEEKDAY("8"),
	/** 토요일 */
	SATURDAY("7"),
	/** 일요일·공휴일 */
	HOLIDAY("9");

	/** API에 보내는 dayCd 값 */
	private final String code;
}
