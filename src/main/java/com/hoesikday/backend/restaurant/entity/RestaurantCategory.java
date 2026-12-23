package com.hoesikday.backend.restaurant.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RestaurantCategory {
	MEAT("고기/구이"),
	KOREAN("한식"),
	CHINESE("중식"),
	JAPANESE("일식/이자카야"),
	WESTERN("양식"),
	PUB("호프/펍"),
	SEAFOOD("해산물"),
	ETC("기타");

	private final String label;
}
