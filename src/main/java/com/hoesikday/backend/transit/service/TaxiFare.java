package com.hoesikday.backend.transit.service;

import com.hoesikday.backend.global.geo.GeoPoints;
import java.time.LocalTime;
import org.locationtech.jts.geom.Point;

/**
 * 택시비 추정 (서울 중형택시, 2023-02 요금).
 * <ul>
 *   <li>거리 = 두 좌표의 직선거리 × {@value #ROAD_FACTOR} (도로가 돌아가는 만큼 보정)</li>
 *   <li>기본요금 {@value #BASE_FARE}원 ({@value #BASE_METERS}m까지), 이후 {@value #METERS_PER_UNIT}m마다
 *       {@value #UNIT_FARE}원. 시간 요금(느리게 갈 때)은 길이 막히는지 알 수 없어 넣지 않는다</li>
 *   <li>심야 할증: 탄 시각 기준 22~23시·02~04시 20%, 23~02시 40%</li>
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
	 * @param from     탄 곳 (x = 경도, y = 위도)
	 * @param to       내릴 곳
	 * @param boarding 탄 시각 (할증 판단). 모르면 null: 할증 없이 계산한다
	 * @return 예상 요금 (원)
	 */
	public static int estimate(Point from, Point to, LocalTime boarding) {
		double meters = distanceMeters(from.getY(), from.getX(), to.getY(), to.getX()) * ROAD_FACTOR;
		int fare = BASE_FARE;
		if (meters > BASE_METERS) {
			fare += (int) Math.ceil((meters - BASE_METERS) / METERS_PER_UNIT) * UNIT_FARE;
		}
		return (int) Math.round(fare * surcharge(boarding) / 100) * 100;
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

	/** 두 위도·경도 사이 직선거리 (m). 계산은 길찾기와 함께 쓰는 {@link GeoPoints#distanceMeters}에 있다 */
	static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
		return GeoPoints.distanceMeters(lat1, lng1, lat2, lng2);
	}
}
