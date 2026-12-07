package com.hoesikday.backend.address;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AddressAreasTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
		// 특별시·광역시: 시·도 줄임 + 구/군
		"서울특별시 강남구 테헤란로 152            | 서울 강남구",
		"부산광역시 기장군 기장읍 기장해안로 147     | 부산 기장군",
		"인천광역시 연수구 송도과학로 32            | 인천 연수구",
		// 도 + 구가 있는 시: 시 + 구
		"경기도 성남시 분당구 정자일로 74           | 성남시 분당구",
		"경기도 수원시 영통구 삼성로 129            | 수원시 영통구",
		// 도 + 구가 없는 시·군: 시·도 줄임 + 시/군
		"경기도 화성시 동탄대로 181                | 경기 화성시",
		"경기도 가평군 가평읍 석봉로 181            | 경기 가평군",
		"강원특별자치도 춘천시 중앙로 1             | 강원 춘천시",
		"전북특별자치도 전주시 완산구 효자로 225     | 전주시 완산구",
		// 세종은 구가 없다
		"세종특별자치시 한누리대로 2130            | 세종시",
		// 규칙에 맞지 않으면 앞의 두 칸
		"Seoul Gangnam-gu Teheran-ro               | Seoul Gangnam-gu",
	})
	void 도로명_주소에서_짧은_지역_이름을_만든다(String roadAddress, String expected) {
		assertThat(AddressAreas.of(roadAddress)).isEqualTo(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = {"서울특별시", "  서울특별시  "})
	void 시_도만_있으면_시_도_줄임만_쓴다(String roadAddress) {
		assertThat(AddressAreas.of(roadAddress)).isEqualTo("서울");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = "   ")
	void 주소가_없으면_null이다(String roadAddress) {
		assertThat(AddressAreas.of(roadAddress)).isNull();
	}
}
