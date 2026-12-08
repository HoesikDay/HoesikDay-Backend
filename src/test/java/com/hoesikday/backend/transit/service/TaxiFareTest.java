package com.hoesikday.backend.transit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

class TaxiFareTest {

	private static final GeometryFactory GEOMETRY = new GeometryFactory(new PrecisionModel(), 4326);

	/** 역삼 숯불갈비 → 교대역: 직선 약 2,153m → 도로 약 2,799m */
	private static final Point YEOKSAM = point(37.5003, 127.0368);
	private static final Point GYODAE = point(37.4934, 127.0140);

	@Test
	void 직선거리에_도로_보정을_곱해_기본요금_뒤로_131m마다_100원을_더한다() {
		assertThat(TaxiFare.distanceMeters(37.5003, 127.0368, 37.4934, 127.0140)).isCloseTo(2153, within(1.0));
		// (2,799 - 1,600) / 131 = 9.15 → 10단위 → 4,800 + 1,000
		assertThat(TaxiFare.estimate(YEOKSAM, GYODAE, LocalTime.of(21, 0))).isEqualTo(5_800);
	}

	@Test
	void 기본거리_안이면_기본요금이다() {
		assertThat(TaxiFare.estimate(YEOKSAM, YEOKSAM, LocalTime.of(21, 0))).isEqualTo(4_800);
		// 시각을 모르면 할증 없이 계산한다
		assertThat(TaxiFare.estimate(YEOKSAM, YEOKSAM, null)).isEqualTo(4_800);
	}

	@Test
	void 탄_시각에_따라_심야_할증을_붙이고_100원_단위로_반올림한다() {
		assertThat(TaxiFare.surcharge(LocalTime.of(21, 59))).isEqualTo(1.0);
		assertThat(TaxiFare.surcharge(LocalTime.of(22, 0))).isEqualTo(1.2);
		assertThat(TaxiFare.surcharge(LocalTime.of(23, 0))).isEqualTo(1.4);
		assertThat(TaxiFare.surcharge(LocalTime.of(1, 59))).isEqualTo(1.4);
		assertThat(TaxiFare.surcharge(LocalTime.of(2, 0))).isEqualTo(1.2);
		assertThat(TaxiFare.surcharge(LocalTime.of(3, 59))).isEqualTo(1.2);
		assertThat(TaxiFare.surcharge(LocalTime.of(4, 0))).isEqualTo(1.0);

		// 5,800 × 1.2 = 6,960 → 7,000, 5,800 × 1.4 = 8,120 → 8,100
		assertThat(TaxiFare.estimate(YEOKSAM, GYODAE, LocalTime.of(22, 30))).isEqualTo(7_000);
		assertThat(TaxiFare.estimate(YEOKSAM, GYODAE, LocalTime.of(0, 30))).isEqualTo(8_100);
	}

	private static Point point(double latitude, double longitude) {
		return GEOMETRY.createPoint(new Coordinate(longitude, latitude));
	}
}
