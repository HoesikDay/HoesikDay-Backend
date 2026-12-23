package com.hoesikday.backend.address.client;

import java.util.regex.Pattern;

/**
 * 행안부 좌표제공 API의 건물 식별값.
 * 순서대로 행정구역코드, 도로명코드, 지하여부(0: 지상, 1: 지하), 건물본번, 건물부번
 */
public record BuildingKey(String admCd, String rnMgtSn, String udrtYn, String buldMnnm, String buldSlno) {

	/** value() 형식. 요청 DTO의 @Pattern에도 사용 */
	public static final String REGEX = "\\d{10}-\\d{12}-[01]-\\d{1,5}-\\d{1,5}";

	/** value()의 최대 길이 (10 + 12 + 1 + 5 + 5 + 구분자 4), 주소 식별값 컬럼 길이 */
	public static final int MAX_LENGTH = 37;

	private static final String SEPARATOR = "-";
	private static final Pattern FORMAT = Pattern.compile(REGEX);

	/** 예) 1168010100-116803122010-0-152-0 */
	public String value() {
		return String.join(SEPARATOR, admCd, rnMgtSn, udrtYn, buldMnnm, buldSlno);
	}

	/** value() 형식이 아니면 IllegalArgumentException */
	public static BuildingKey parse(String value) {
		if (value == null || !FORMAT.matcher(value).matches()) {
			throw new IllegalArgumentException("주소 식별값 형식이 올바르지 않습니다: " + value);
		}
		String[] parts = value.split(SEPARATOR);
		return new BuildingKey(parts[0], parts[1], parts[2], parts[3], parts[4]);
	}
}
