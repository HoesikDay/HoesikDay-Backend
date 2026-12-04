package com.hoesikday.backend.user.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DietTagsConverterTest {

	private final DietTagsConverter converter = new DietTagsConverter();

	@Test
	void 빈_목록과_null은_빈_문자열로_저장한다() {
		assertThat(converter.convertToDatabaseColumn(Set.of())).isEmpty();
		assertThat(converter.convertToDatabaseColumn(null)).isEmpty();
	}

	@Test
	void 넣은_순서와_상관없이_enum_선언_순서로_저장한다() {
		Set<DietTag> tags = new LinkedHashSet<>(List.of(DietTag.PORK, DietTag.SEAFOOD));

		assertThat(converter.convertToDatabaseColumn(tags)).isEqualTo("SEAFOOD,PORK");
	}

	@Test
	void 저장된_문자열을_목록으로_읽는다() {
		assertThat(converter.convertToEntityAttribute("SEAFOOD,PORK"))
			.containsExactly(DietTag.SEAFOOD, DietTag.PORK);
		assertThat(converter.convertToEntityAttribute("")).isEmpty();
		assertThat(converter.convertToEntityAttribute(null)).isEmpty();
	}

	@Test
	void 읽은_목록은_고칠_수_없다() {
		Set<DietTag> tags = converter.convertToEntityAttribute("SEAFOOD");

		assertThatThrownBy(() -> tags.add(DietTag.PORK)).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void 모르는_값이_저장되어_있으면_예외가_난다() {
		// 태그를 지우거나 이름을 바꾸면서 데이터를 옮기지 않은 경우: 조용히 버리지 않고 드러낸다
		assertThatThrownBy(() -> converter.convertToEntityAttribute("SEAFOOD,NO_SUCH_TAG"))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
