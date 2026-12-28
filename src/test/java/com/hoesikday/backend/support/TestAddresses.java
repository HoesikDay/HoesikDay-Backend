package com.hoesikday.backend.support;

/**
 * 테스트용 주소 (도로명 주소 + 주소 식별값), 좌표는 FakeJusoCoordConfiguration에서 응답.
 * 강남(테헤란로 152)의 식별값만 실제 값이고, 나머지는 형식만 맞춘 값
 */
public final class TestAddresses {

	public static final String GANGNAM = "서울특별시 강남구 테헤란로 152";
	public static final String GANGNAM_KEY = "1168010100-116803122010-0-152-0";

	public static final String YEOKSAM = "서울특별시 강남구 테헤란로 28";
	public static final String YEOKSAM_KEY = "1168010100-116803122010-0-28-0";

	public static final String PANGYO = "경기도 성남시 분당구 판교역로 166";
	public static final String PANGYO_KEY = "4113510900-411354350192-0-166-0";

	public static final String JEONGJA = "경기도 성남시 분당구 정자일로 74";
	public static final String JEONGJA_KEY = "4113510300-411353166005-0-74-0";

	/** 행안부에 좌표가 없는 주소 (빈 결과) */
	public static final String NO_COORD_KEY = "1111111111-111111111111-0-1-0";

	/** 행안부 장애 (503) */
	public static final String DOWN_KEY = "2222222222-222222222222-0-1-0";

	private TestAddresses() {
	}
}
