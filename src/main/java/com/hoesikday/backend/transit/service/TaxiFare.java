package com.hoesikday.backend.transit.service;

import java.time.LocalTime;

/**
 * 서울 중형택시 요금 계산 (2023-02 요금).
 * <ul>
 *   <li>심야 할증: 탄 시각 기준 22~23시·02~04시 20%, 23~02시 40%. 카카오모빌리티 택시 요금에는 할증이 들어 있지 않아
 *       ({@link #withSurcharge}) 우리가 곱한다</li>
 *   <li>카카오를 쓸 수 없을 때의 추정 ({@link #estimate}): 거리 = 직선거리 × {@value #ROAD_FACTOR} (도로가 돌아가는 만큼 보정),
 *       기본요금 {@value #BASE_FARE}원 ({@value #BASE_METERS}m까지), 이후 {@value #METERS_PER_UNIT}m마다
 *       {@value #UNIT_FARE}원. 시간 요금(느리게 갈 때)은 길이 막히는지 알 수 없어 넣지 않는다</li>
 *   <li>100원 단위로 반올림한다</li>
 * </ul>
 * 경기·인천 택시 요금 차이, 시계 외 할증은 반영하지 않는다.
 */
public final class TaxiFare {

	static final double ROAD_FACTOR = 1.3;
	static final int BASE_FARE = 4_800;
	static final int BASE_METERS = 1_600;
	static final int METERS_PER_UNIT = 131;
	static final int UNIT_FARE = 100;

	private TaxiFare() {
	}

	/**
	 * 심야 할증을 붙인 요금
	 *
	 * @param fare     할증 전 요금 (원)
	 * @param boarding 탄 시각. 모르면 null: 할증 없이 100원 단위로만 맞춘다
	 */
	public static int withSurcharge(int fare, LocalTime boarding) {
		return (int) Math.round(fare * surcharge(boarding) / 100) * 100;
	}

	/**
	 * 직선거리로 어림한 요금 (할증 포함)
	 *
	 * @param straightMeters 탄 곳과 내릴 곳의 직선거리 (m)
	 * @param boarding       탄 시각. 모르면 null
	 */
	public static int estimate(double straightMeters, LocalTime boarding) {
		double meters = straightMeters * ROAD_FACTOR;
		int fare = BASE_FARE;
		if (meters > BASE_METERS) {
			fare += (int) Math.ceil((meters - BASE_METERS) / METERS_PER_UNIT) * UNIT_FARE;
		}
		return withSurcharge(fare, boarding);
	}

	/** 심야 할증 배율 */
	static double surcharge(LocalTime boarding) {
		if (boarding == null) {
			return 1.0;
		}
		int hour = boarding.getHour();
		if (hour == 23 || hour < 2) {
			return 1.4;
		}
		if (hour == 22 || hour < 4) {
			return 1.2;
		}
		return 1.0;
	}
}
