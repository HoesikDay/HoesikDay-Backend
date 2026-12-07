package com.hoesikday.backend.room.entity;

import java.time.LocalDate;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 홈 목록에서 보여주는 회식 진행 상태. DB에 저장하지 않고 확정 날짜와 오늘 날짜로 계산한다.
 * <ul>
 *   <li>진행 중: 아직 확정 안 됨</li>
 *   <li>확정: 확정됐고 회식 날짜가 아직 안 지남 (회식 당일 포함)</li>
 *   <li>완료: 확정된 날짜가 지남</li>
 * </ul>
 * 저장하지 않는 이유: "완료"는 날짜가 지나면 저절로 바뀌어야 하는데, 저장하면 매일 바꿔 주는 작업이 따로 필요하다.
 */
@Getter
@RequiredArgsConstructor
public enum RoomProgress {

	PLANNING("진행 중"),
	CONFIRMED("확정"),
	DONE("완료");

	private final String label;

	/**
	 * @param confirmedDate 확정된 날짜 (확정 전이면 null)
	 * @param today 한국 시간 기준 오늘
	 */
	public static RoomProgress of(LocalDate confirmedDate, LocalDate today) {
		if (confirmedDate == null) {
			return PLANNING;
		}
		return confirmedDate.isBefore(today) ? DONE : CONFIRMED;
	}
}
