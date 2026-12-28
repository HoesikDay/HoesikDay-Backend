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
 * 태그로 사용자를 검색하지 않아 별도 테이블 대신 한 컬럼에 저장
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
