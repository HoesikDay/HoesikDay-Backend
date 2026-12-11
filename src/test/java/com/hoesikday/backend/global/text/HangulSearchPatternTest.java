package com.hoesikday.backend.global.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class HangulSearchPatternTest {

	@Test
	void 초성은_그_초성으로_시작하는_모든_글자로_바꾼다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("ㄱㄴ");

		assertThat(pattern.regex()).isEqualTo("[가-깋][나-닣]");
		assertThat(pattern.matches("강남")).isTrue();
		assertThat(pattern.matches("광나루")).isTrue();
		assertThat(pattern.matches("신강남")).isTrue();
		assertThat(pattern.matches("역삼")).isFalse();
	}

	@Test
	void 초성_한_글자는_그_초성으로_시작하는_이름만_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("ㄱ");

		assertThat(pattern.regex()).isEqualTo("^[가-깋]");
		assertThat(pattern.matches("강남")).isTrue();
		assertThat(pattern.matches("신강남")).isFalse();
	}

	@Test
	void 된소리_초성도_찾는다() {
		assertThat(HangulSearchPattern.of("ㄲ").matches("까치산")).isTrue();
		assertThat(HangulSearchPattern.of("ㄲ").matches("가산")).isFalse();
	}

	@Test
	void 받침_없는_마지막_글자는_받침이_붙은_글자까지_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("가");

		assertThat(pattern.matches("강남")).isTrue();
		assertThat(pattern.matches("가산디지털단지")).isTrue();
		assertThat(pattern.matches("거여")).isFalse();
	}

	@Test
	void 받침_없는_마지막_글자는_이중_모음이_되는_글자까지_찾는다() {
		// 광: ㄱ ㅗ ㅏ ㅇ 순서로 치므로 "고"를 친 순간에도 나와야 한다
		assertThat(HangulSearchPattern.of("고").matches("광명")).isTrue();
		assertThat(HangulSearchPattern.of("구").matches("월곡")).isFalse();
		assertThat(HangulSearchPattern.of("구").matches("권선")).isTrue();
		assertThat(HangulSearchPattern.of("으").matches("의정부")).isTrue();
	}

	@Test
	void 앞_글자는_그대로_마지막_초성은_범위로_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("강ㄴ");

		assertThat(pattern.regex()).isEqualTo("강[나-닣]");
		assertThat(pattern.matches("강남")).isTrue();
		assertThat(pattern.matches("광나루")).isFalse();
	}

	@Test
	void 받침_있는_마지막_글자는_받침이_다음_글자의_초성인_경우까지_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("간");

		assertThat(pattern.matches("간석")).isTrue();
		assertThat(pattern.matches("가능")).isTrue();
		assertThat(pattern.matches("가산")).isFalse();
	}

	@Test
	void 받침_있는_마지막_글자는_겹받침이_되는_글자까지_찾는다() {
		// 닭: ㄷ ㅏ ㄹ ㄱ 순서로 치므로 "달"을 친 순간에도 나와야 한다
		assertThat(HangulSearchPattern.of("달").matches("닭갈비")).isTrue();
		assertThat(HangulSearchPattern.of("달").matches("달미")).isTrue();
		assertThat(HangulSearchPattern.of("달").matches("다리")).isTrue();
	}

	@Test
	void 겹받침_마지막_글자는_뒤_자음이_다음_글자의_초성인_경우까지_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("닭");

		assertThat(pattern.matches("닭갈비")).isTrue();
		assertThat(pattern.matches("달걀")).isTrue();
		assertThat(pattern.matches("달미")).isFalse();
	}

	@Test
	void 겹자음_낱자는_초성_두_개로_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("ㄳ");

		assertThat(pattern.regex()).isEqualTo("[가-깋][사-싷]");
		assertThat(pattern.matches("가산")).isTrue();
		assertThat(HangulSearchPattern.of("ㅄ").matches("부산")).isTrue();
	}

	@Test
	void 완성된_앞_글자는_그대로_찾는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("강남");

		assertThat(pattern.matchesWhole("강남")).isTrue();
		assertThat(pattern.matchesStart("강남구청")).isTrue();
		assertThat(pattern.matches("신강남")).isTrue();
		assertThat(pattern.matches("광남")).isFalse();
	}

	@Test
	void 영어는_대소문자를_가리지_않는다() {
		HangulSearchPattern pattern = HangulSearchPattern.of("dmc");

		assertThat(pattern.regex()).isEqualTo("dmc");
		assertThat(pattern.matches("DMC")).isTrue();
	}

	@Test
	void 기호는_글자_그대로_찾는다() {
		assertThat(HangulSearchPattern.of("%").regex()).isEqualTo("\\%");
		assertThat(HangulSearchPattern.of(".").matches("가")).isFalse();
		assertThat(HangulSearchPattern.of(".").matches("a.b")).isTrue();
		assertThat(HangulSearchPattern.of("(").matches("서울(1)")).isTrue();
		assertThat(HangulSearchPattern.of("시청·").matches("시청·용인대")).isTrue();
		assertThat(HangulSearchPattern.of("[ㄱ").matches("[가")).isTrue();
	}

	@Test
	void 모음_낱자와_이모지는_그대로_찾는다() {
		assertThat(HangulSearchPattern.of("ㅏ").regex()).isEqualTo("ㅏ");
		assertThat(HangulSearchPattern.of("🚇").matches("🚇역")).isTrue();
	}

	@Test
	void 빈_검색어는_받지_않는다() {
		assertThatThrownBy(() -> HangulSearchPattern.of("")).isInstanceOf(IllegalArgumentException.class);
	}
}
