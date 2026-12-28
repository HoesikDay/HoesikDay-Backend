package com.hoesikday.backend.restaurant.entity;

/** DB 컬럼이 VARCHAR(10)이라 상수 이름은 10자 이하 */
public enum SyncStatus {
	RUNNING,
	SUCCESS,
	FAILED
}
