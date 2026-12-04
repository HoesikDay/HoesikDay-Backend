package com.hoesikday.backend.user.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 못 먹는 음식
 * <p>
 * DB에는 enum 이름(코드)이 저장되고, 화면에는 {@link #label}을 보여준다.
 * "없어요"는 값이 아니라 빈 목록으로 표현한다.
 * 목록은 프론트 시안 기준이라 바뀔 수 있다. 값을 지우거나 이름을 바꾸면 저장된 데이터를 함께 옮겨야 한다.
 */
@Getter
@RequiredArgsConstructor
public enum DietTag {
	/** 해산물 */
	SEAFOOD("해산물"),
	/** 갑각류 */
	CRUSTACEAN("갑각류"),
	/** 날것·회 */
	RAW("날것·회"),
	/** 매운 음식 */
	SPICY("매운 음식"),
	/** 돼지고기 */
	PORK("돼지고기"),
	/** 소고기 */
	BEEF("소고기"),
	/** 유제품 */
	DAIRY("유제품"),
	/** 비건 */
	VEGAN("비건");

	/** 화면 표시용 한글 이름 */
	private final String label;
}
