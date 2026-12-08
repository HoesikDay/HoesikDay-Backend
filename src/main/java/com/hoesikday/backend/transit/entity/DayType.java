package com.hoesikday.backend.transit.entity;

/**
 * 시각표 요일 구분. 토요일 시각표는 일부 노선에만 있어 토요일도 휴일 시각표를 쓴다
 */
public enum DayType {
	/** 평일 */
	WEEKDAY,
	/** 토요일·일요일·공휴일 */
	HOLIDAY
}
