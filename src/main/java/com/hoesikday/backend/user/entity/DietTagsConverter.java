package com.hoesikday.backend.user.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 못 먹는 음식 목록 ↔ 컬럼 문자열 ("SEAFOOD,PORK", 없으면 "").
 * <p>
 * 태그로 사용자를 검색할 일이 없고 항상 사용자 단위로 읽으므로 별도 테이블 대신 한 컬럼에 저장한다.
 * EnumSet이라 순서는 enum 선언 순서로 고정되어, 같은 태그 조합은 항상 같은 문자열이 된다.
 */
@Converter
public class DietTagsConverter implements AttributeConverter<Set<DietTag>, String> {

	private static final String DELIMITER = ",";

	@Override
	public String convertToDatabaseColumn(Set<DietTag> tags) {
		if (tags == null || tags.isEmpty()) {
			return "";
		}
		return EnumSet.copyOf(tags).stream()
			.map(DietTag::name)
			.collect(Collectors.joining(DELIMITER));
	}

	@Override
	public Set<DietTag> convertToEntityAttribute(String column) {
		if (column == null || column.isBlank()) {
			return Collections.unmodifiableSet(EnumSet.noneOf(DietTag.class));
		}
		return Collections.unmodifiableSet(Arrays.stream(column.split(DELIMITER))
			.map(String::trim)
			.map(DietTag::valueOf)
			.collect(Collectors.toCollection(() -> EnumSet.noneOf(DietTag.class))));
	}
}
