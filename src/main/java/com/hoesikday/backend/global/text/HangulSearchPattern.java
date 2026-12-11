package com.hoesikday.backend.global.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 한글 검색어를 "입력 중인 글자까지 찾는" 정규식으로 바꾼다. 역 검색에 쓴다.
 * <ul>
 *   <li>초성: {@code ㄱㄴ} → {@code [가-깋][나-닣]} (강남, 광나루). 초성 한 글자({@code ㄱ})는 그 초성으로 시작하는 이름만</li>
 *   <li>덜 친 마지막 글자 (받침 없음): {@code 가} → 가·각·간…·갛 (강남). 이중 모음이 될 수 있으면 함께 ({@code 고} → 과·괘·괴도)</li>
 *   <li>덜 친 마지막 글자 (받침 있음): 받침이 다음 글자의 초성일 수 있다. {@code 간} → 간… 또는 가 + ㄴ으로 시작하는 글자 (간석, 가능).
 *       겹받침이 될 수 있으면 함께 ({@code 달} → 닭)</li>
 *   <li>겹받침: {@code 닭} → 닭 또는 달 + ㄱ으로 시작하는 글자. 겹자음 낱자: {@code ㄳ} → ㄱ·ㅅ 초성 두 글자</li>
 *   <li>그 밖의 글자(완성된 앞 글자, 영어, 숫자)는 그대로, 기호는 글자 그대로 찾도록 이스케이프한다</li>
 * </ul>
 * 만든 식은 PostgreSQL 정규식(ARE)과 Java 정규식에서 똑같이 동작하도록 문자 범위·{@code (?:)}·이스케이프만 쓴다.
 * DB에서는 {@code name ~* :regex}로 거르고, 순위(같음·시작함·들어감)는 같은 식으로 Java에서 매긴다.
 * <p>
 * 한글 정규식은 trigram 인덱스를 못 탄다 (PostgreSQL 17 확인). 행이 수백 개인 역 검색에만 쓰고,
 * 음식점 검색(약 10만 개)에는 쓰지 않는다.
 */
public final class HangulSearchPattern {

	private static final char SYLLABLE_FIRST = '가';
	private static final char SYLLABLE_LAST = '힣';
	private static final int MEDIALS = 21;
	private static final int FINALS = 28;
	private static final int PER_INITIAL = MEDIALS * FINALS;

	/** 호환 자모(ㄱ, ㄲ …) → 초성 번호 */
	private static final String INITIAL_JAMO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";

	/** 겹자음 낱자 → 초성 두 개 (ㄳ → ㄱ, ㅅ) */
	private static final Map<Character, String> COMPOUND_JAMO = Map.of(
		'ㄳ', "ㄱㅅ", 'ㄵ', "ㄴㅈ", 'ㄶ', "ㄴㅎ", 'ㄺ', "ㄹㄱ", 'ㄻ', "ㄹㅁ", 'ㄼ', "ㄹㅂ", 'ㄽ', "ㄹㅅ",
		'ㄾ', "ㄹㅌ", 'ㄿ', "ㄹㅍ", 'ㅀ', "ㄹㅎ");
	private static final char COMPOUND_JAMO_BS = 'ㅄ';

	/** 받침 번호 → 그 받침이 다음 글자의 초성이 될 때의 초성 번호 (-1: 초성이 될 수 없음 = 겹받침·없음) */
	private static final int[] FINAL_TO_INITIAL = {
		-1, 0, 1, -1, 2, -1, -1, 3, 5, -1, -1, -1, -1, -1, -1, -1, 6, 7, -1, 9, 10, 11, 12, 14, 15, 16, 17, 18};

	/** 겹받침 번호 → {앞 받침 번호, 뒤 초성 번호} (닭의 ㄺ → 달의 ㄹ + 초성 ㄱ) */
	private static final Map<Integer, int[]> COMPOUND_FINAL = Map.ofEntries(
		Map.entry(3, new int[] {1, 9}), Map.entry(5, new int[] {4, 12}), Map.entry(6, new int[] {4, 18}),
		Map.entry(9, new int[] {8, 0}), Map.entry(10, new int[] {8, 6}), Map.entry(11, new int[] {8, 7}),
		Map.entry(12, new int[] {8, 9}), Map.entry(13, new int[] {8, 16}), Map.entry(14, new int[] {8, 17}),
		Map.entry(15, new int[] {8, 18}), Map.entry(18, new int[] {17, 9}));

	/** 받침 번호 → 한 자모를 더 치면 될 수 있는 겹받침 번호들 (달의 ㄹ → 닭·닮…) */
	private static final Map<Integer, int[]> FINAL_EXTENSIONS = Map.of(
		1, new int[] {3}, 4, new int[] {5, 6}, 8, new int[] {9, 10, 11, 12, 13, 14, 15}, 17, new int[] {18});

	/** 중성 번호 → 한 자모를 더 치면 될 수 있는 이중 모음 번호들 (ㅗ → ㅘ·ㅙ·ㅚ, ㅜ → ㅝ·ㅞ·ㅟ, ㅡ → ㅢ) */
	private static final Map<Integer, int[]> MEDIAL_EXTENSIONS = Map.of(
		8, new int[] {9, 10, 11}, 13, new int[] {14, 15, 16}, 18, new int[] {19});

	private final String regex;
	private final Pattern compiled;

	private HangulSearchPattern(String regex) {
		this.regex = regex;
		this.compiled = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	/**
	 * @param keyword 공백을 정리한, 비어 있지 않은 검색어
	 */
	public static HangulSearchPattern of(String keyword) {
		if (keyword == null || keyword.isEmpty()) {
			throw new IllegalArgumentException("검색어가 비어 있습니다.");
		}
		int[] codePoints = keyword.codePoints().toArray();
		StringBuilder body = new StringBuilder();
		for (int i = 0; i < codePoints.length; i++) {
			body.append(unit(codePoints[i], i == codePoints.length - 1));
		}
		// 초성 한 글자는 너무 많이 맞으므로 그 초성으로 시작하는 이름만 찾는다
		boolean singleInitial = codePoints.length == 1 && isInitialJamo(codePoints[0]);
		return new HangulSearchPattern(singleInitial ? "^" + body : body.toString());
	}

	/** DB 조건에 넣을 정규식 ({@code name ~* :regex}) */
	public String regex() {
		return regex;
	}

	/** 이름에 맞는 부분이 있는지 */
	public boolean matches(String name) {
		return compiled.matcher(name).find();
	}

	/** 이름 전체가 맞는지 (검색어와 "같은" 이름) */
	public boolean matchesWhole(String name) {
		return compiled.matcher(name).matches();
	}

	/** 이름이 검색어로 시작하는지 */
	public boolean matchesStart(String name) {
		return compiled.matcher(name).lookingAt();
	}

	private static String unit(int codePoint, boolean last) {
		if (isInitialJamo(codePoint)) {
			return initialRange(INITIAL_JAMO.indexOf(codePoint));
		}
		String pair = compoundJamoPair(codePoint);
		if (pair != null) {
			return initialRange(INITIAL_JAMO.indexOf(pair.charAt(0))) + initialRange(INITIAL_JAMO.indexOf(pair.charAt(1)));
		}
		if (last && codePoint >= SYLLABLE_FIRST && codePoint <= SYLLABLE_LAST) {
			return lastSyllable((char) codePoint);
		}
		return literal(codePoint);
	}

	/**
	 * 마지막 완성 글자: 아직 덜 친 글자일 수 있다.
	 * 받침이 없으면 같은 초성·중성의 모든 받침(과 이중 모음), 받침이 있으면 겹받침이 되거나 받침이 다음 글자 초성이 되는 경우까지.
	 */
	private static String lastSyllable(char c) {
		int index = c - SYLLABLE_FIRST;
		int initial = index / PER_INITIAL;
		int medial = (index % PER_INITIAL) / FINALS;
		int fin = index % FINALS;

		List<String> alternatives = new ArrayList<>();
		if (fin == 0) {
			alternatives.add(anyFinal(initial, medial));
			for (int extended : MEDIAL_EXTENSIONS.getOrDefault(medial, new int[0])) {
				alternatives.add(anyFinal(initial, extended));
			}
			return group(alternatives);
		}

		StringBuilder sameStart = new StringBuilder().append(c);
		for (int extended : FINAL_EXTENSIONS.getOrDefault(fin, new int[0])) {
			sameStart.append(syllable(initial, medial, extended));
		}
		alternatives.add(sameStart.length() == 1 ? sameStart.toString() : "[" + sameStart + "]");

		int[] split = COMPOUND_FINAL.get(fin);
		if (split != null) {
			// 닭 → 달 + ㄱ으로 시작하는 글자
			alternatives.add(syllable(initial, medial, split[0]) + initialRange(split[1]));
		} else if (FINAL_TO_INITIAL[fin] >= 0) {
			// 간 → 가 + ㄴ으로 시작하는 글자
			alternatives.add(syllable(initial, medial, 0) + initialRange(FINAL_TO_INITIAL[fin]));
		}
		return group(alternatives);
	}

	/** 겹자음 낱자면 초성 두 개 (ㄳ → "ㄱㅅ"), 아니면 null */
	private static String compoundJamoPair(int codePoint) {
		if (codePoint == COMPOUND_JAMO_BS) {
			return "ㅂㅅ";
		}
		return codePoint <= Character.MAX_VALUE ? COMPOUND_JAMO.get((char) codePoint) : null;
	}

	private static boolean isInitialJamo(int codePoint) {
		return codePoint <= Character.MAX_VALUE && INITIAL_JAMO.indexOf(codePoint) >= 0;
	}

	/** 초성이 같은 모든 글자 ([가-깋]) */
	private static String initialRange(int initial) {
		char first = (char) (SYLLABLE_FIRST + initial * PER_INITIAL);
		return "[" + first + "-" + (char) (first + PER_INITIAL - 1) + "]";
	}

	/** 초성·중성이 같은 모든 글자 ([가-갛]) */
	private static String anyFinal(int initial, int medial) {
		char first = syllable(initial, medial, 0);
		return "[" + first + "-" + (char) (first + FINALS - 1) + "]";
	}

	private static char syllable(int initial, int medial, int fin) {
		return (char) (SYLLABLE_FIRST + initial * PER_INITIAL + medial * FINALS + fin);
	}

	private static String group(List<String> alternatives) {
		return alternatives.size() == 1 ? alternatives.getFirst() : "(?:" + String.join("|", alternatives) + ")";
	}

	/**
	 * 글자·숫자는 그대로, 기호는 앞에 \를 붙여 글자 그대로 찾게 한다 (PostgreSQL·Java 정규식 모두 \기호 = 그 기호).
	 * 이모지처럼 기본 다국어 평면 밖의 글자는 정규식 기호가 아니므로 그대로 둔다.
	 */
	private static String literal(int codePoint) {
		String text = Character.toString(codePoint);
		if (Character.isLetterOrDigit(codePoint) || Character.isSupplementaryCodePoint(codePoint)) {
			return text;
		}
		return "\\" + text;
	}
}
