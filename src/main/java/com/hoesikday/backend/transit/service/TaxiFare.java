package com.hoesikday.backend.transit.service;

import java.time.LocalTime;

/** 서울 중형택시 요금 계산 (2023-02 요금, 100원 단위 반올림). 경기·인천 요금 차이와 시계 외 할증은 미반영 */
public final class TaxiFare {

	static final double ROAD_FACTOR = 1.3;
	static final int BASE_FARE = 4_800;
	static final int BASE_METERS = 1_600;
	static final int METERS_PER_UNIT = 131;
	static final int UNIT_FARE = 100;

	private TaxiFare() {
	}

	/** 카카오모빌리티 요금에 없는 심야 할증 적용. 탄 시각이 null이면 할증 없이 계산 */
	public static int withSurcharge(int fare, LocalTime boarding) {
		return (int) Math.round(fare * surcharge(boarding) / 100) * 100;
	}

	/**
	 * 카카오를 쓸 수 없을 때의 추정 요금 (할증 포함). 도로가 돌아가는 만큼 직선거리에 ROAD_FACTOR를 곱하고,
	 * 막히는 정도를 알 수 없어 시간 요금은 제외
	 */
	public static int estimate(double straightMeters, LocalTime boarding) {
		double meters = straightMeters * ROAD_FACTOR;
		int fare = BASE_FARE;
		if (meters > BASE_METERS) {
			fare += (int) Math.ceil((meters - BASE_METERS) / METERS_PER_UNIT) * UNIT_FARE;
		}
		return withSurcharge(fare, boarding);
	}

	/** 탄 시각 기준 22~23시·02~04시 20%, 23~02시 40% */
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
