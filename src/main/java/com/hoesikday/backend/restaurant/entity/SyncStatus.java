package com.hoesikday.backend.restaurant.entity;

/**
 * 음식점 동기화 실행 상태
 * <p>
 * DB 컬럼이 VARCHAR(10)이므로 상수 이름은 10자를 넘으면 안 된다.
 */
public enum SyncStatus {
	/** 실행 중 */
	RUNNING,
	/** 성공 */
	SUCCESS,
	/** 실패 */
	FAILED
}
