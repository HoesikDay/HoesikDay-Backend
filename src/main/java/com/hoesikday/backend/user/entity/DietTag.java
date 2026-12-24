package com.hoesikday.backend.user.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** DB에 enum 이름을 저장하므로, 값 삭제나 이름 변경 시 저장된 데이터도 함께 이전 필요 */
@Getter
@RequiredArgsConstructor
public enum DietTag {
	SEAFOOD("해산물"),
	CRUSTACEAN("갑각류"),
	RAW("날것·회"),
	SPICY("매운 음식"),
	PORK("돼지고기"),
	BEEF("소고기"),
	DAIRY("유제품"),
	VEGAN("비건");

	private final String label;
}
