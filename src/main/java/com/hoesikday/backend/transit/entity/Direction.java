package com.hoesikday.backend.transit.entity;

/**
 * 열차 방향
 */
public enum Direction {
	/** 상행 */
	UP,
	/** 하행 */
	DOWN,
	/** 외선 (2호선 순환) */
	OUTER,
	/** 내선 (2호선 순환) */
	INNER
}
