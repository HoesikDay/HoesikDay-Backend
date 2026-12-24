package com.hoesikday.backend.room.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * "2차까지"는 끝나는 시각이 없어 시각 대신 고른 값을 저장.
 * DB 컬럼이 VARCHAR(20)이라 상수 이름은 20자 이하
 */
@Getter
@RequiredArgsConstructor
public enum RoomDuration {

	TWO_HOURS("2시간", 120),
	TWO_HALF_HOURS("2시간 반", 150),
	THREE_HOURS("3시간", 180),
	/** 끝나는 시각은 4시간으로 계산 */
	SECOND_ROUND("2차까지", 240);

	private final String label;

	/** 끝나는 시각 계산용 (분) */
	private final int minutes;
}
