package com.hoesikday.backend.room.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 회식 예상 소요 시간 (회식 만들기에서 고른 값).
 * <p>
 * "2차까지"는 끝나는 시각이 정해져 있지 않아 끝 시각 대신 고른 값을 그대로 저장한다.
 * 막차 계산처럼 끝나는 시각이 필요하면 {@link #getMinutes()}로 계산한다.
 * DB 컬럼이 VARCHAR(20)이므로 상수 이름은 20자를 넘으면 안 된다.
 */
@Getter
@RequiredArgsConstructor
public enum RoomDuration {

	TWO_HOURS("2시간", 120),
	TWO_HALF_HOURS("2시간 반", 150),
	THREE_HOURS("3시간", 180),
	/** 2차까지. 끝나는 시각 계산에는 4시간으로 본다 */
	SECOND_ROUND("2차까지", 240);

	private final String label;

	/** 끝나는 시각 계산에 쓰는 분 */
	private final int minutes;
}
