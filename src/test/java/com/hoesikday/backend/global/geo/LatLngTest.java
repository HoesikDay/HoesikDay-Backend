package com.hoesikday.backend.global.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class LatLngTest {

	@Test
	void 직선거리는_하버사인으로_잰다() {
		// 위도 0.01도 ≈ 1,112m
		double meters = new LatLng(37.50, 127.0).distanceMetersTo(new LatLng(37.51, 127.0));
		assertThat(meters).isCloseTo(1112, within(2.0));
	}
}
