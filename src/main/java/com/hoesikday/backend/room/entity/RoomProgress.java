package com.hoesikday.backend.room.entity;

import java.time.LocalDate;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 회식 진행 상태. 날짜가 지나면 저절로 "완료"가 되도록 저장하지 않고 확정 날짜와 오늘로 계산.
 * 회식 당일은 확정, 다음 날부터 완료
 */
@Getter
@RequiredArgsConstructor
public enum RoomProgress {

	PLANNING("진행 중"),
	CONFIRMED("확정"),
	DONE("완료");

	private final String label;

	/** confirmedDate: 확정 전이면 null, today: 한국 시간 기준 오늘 */
	public static RoomProgress of(LocalDate confirmedDate, LocalDate today) {
		if (confirmedDate == null) {
			return PLANNING;
		}
		return confirmedDate.isBefore(today) ? DONE : CONFIRMED;
	}
}
