package com.hoesikday.backend.restaurant.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 음식점 카테고리
 * <p>
 * DB에는 enum 이름(코드)이 저장되고, 화면에는 {@link #label}을 보여준다.
 */
@Getter
@RequiredArgsConstructor
public enum RestaurantCategory {
	/** 고기/구이 */
	MEAT("고기/구이"),
	/** 한식 */
	KOREAN("한식"),
	/** 중식 */
	CHINESE("중식"),
	/** 일식/이자카야 */
	JAPANESE("일식/이자카야"),
	/** 양식 */
	WESTERN("양식"),
	/** 호프/펍 */
	PUB("호프/펍"),
	/** 해산물 */
	SEAFOOD("해산물"),
	/** 기타 */
	ETC("기타");

	/** 화면 표시용 한글 이름 */
	private final String label;
}
