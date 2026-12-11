package com.hoesikday.backend.restaurant.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RestaurantServiceTest {

	@Test
	void 두_글자_이하면_짧은_검색어다() {
		assertThat(RestaurantService.isShortKeyword("회")).isTrue();
		assertThat(RestaurantService.isShortKeyword("곱창")).isTrue();
		assertThat(RestaurantService.isShortKeyword("BB")).isTrue();
		// 이모지처럼 두 칸(char)을 쓰는 글자도 한 글자로 센다
		assertThat(RestaurantService.isShortKeyword("🍺회")).isTrue();
	}

	@Test
	void 세_글자_이상이면_짧은_검색어가_아니다() {
		assertThat(RestaurantService.isShortKeyword("삼겹살")).isFalse();
		assertThat(RestaurantService.isShortKeyword("BBQ")).isFalse();
		assertThat(RestaurantService.isShortKeyword("숯불갈비")).isFalse();
	}
}
