package com.hoesikday.backend.transit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.hoesikday.backend.global.geo.GeoPoints;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class TaxiFareTest {

	/** 역삼 숯불갈비 → 교대역: 직선 약 2,153m → 도로 약 2,799m */
	private static final double YEOKSAM_TO_GYODAE = GeoPoints.distanceMeters(37.5003, 127.0368, 37.4934, 127.0140);

	@Test
	void 직선거리에_도로_보정을_곱해_기본요금_뒤로_131m마다_100원을_더한다() {
		assertThat(YEOKSAM_TO_GYODAE).isCloseTo(2153, within(1.0));
		// (2,799 - 1,600) / 131 = 9.15 → 10단위 → 4,800 + 1,000
		assertThat(TaxiFare.estimate(YEOKSAM_TO_GYODAE, LocalTime.of(21, 0))).isEqualTo(5_800);
	}

	@Test
	void 기본거리_안이면_기본요금이다() {
		assertThat(TaxiFare.estimate(0, LocalTime.of(21, 0))).isEqualTo(4_800);
		// 시각을 모르면 할증 없이 계산한다
		assertThat(TaxiFare.estimate(0, null)).isEqualTo(4_800);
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
		assertThat(TaxiFare.estimate(YEOKSAM_TO_GYODAE, LocalTime.of(22, 30))).isEqualTo(7_000);
		assertThat(TaxiFare.estimate(YEOKSAM_TO_GYODAE, LocalTime.of(0, 30))).isEqualTo(8_100);
	}

	@Test
	void 카카오_요금에는_할증만_붙인다() {
		// 카카오 18,600원 (강남역 → 마포구청, 23시 출발 실호출) × 1.4 = 26,040 → 26,000
		assertThat(TaxiFare.withSurcharge(18_600, LocalTime.of(23, 0))).isEqualTo(26_000);
		assertThat(TaxiFare.withSurcharge(20_100, LocalTime.of(14, 0))).isEqualTo(20_100);
		assertThat(TaxiFare.withSurcharge(18_620, null)).isEqualTo(18_600);
	}
}
