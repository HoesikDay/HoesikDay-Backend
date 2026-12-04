package com.hoesikday.backend.address.controller;

import static org.hamcrest.Matchers.empty;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.client.JusoAddress;
import com.hoesikday.backend.address.client.JusoClient;
import com.hoesikday.backend.address.client.JusoSearchResult;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 주소 검색 API. 행안부 호출(JusoClient)은 가짜로 바꾸고, 요청부터 JSON 응답까지 확인한다. 토큰 없이 호출한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AddressControllerTest {

	private static final JusoAddress GANGNAM_FINANCE = new JusoAddress(
		"서울특별시 강남구 테헤란로 152", "서울특별시 강남구 역삼동 737 강남파이낸스센터", "역삼동", "강남파이낸스센터", "06236",
		new BuildingKey("1168010100", "116803122010", "0", "152", "0"));

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private JusoClient jusoClient;

	@Test
	void 토큰_없이_검색하면_주소와_저장용_식별값을_돌려준다() throws Exception {
		given(jusoClient.search("테헤란로 152", 1, 10)).willReturn(new JusoSearchResult(1, List.of(GANGNAM_FINANCE), null));

		search("  테헤란로 152 ", 1)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.totalCount").value(1))
			.andExpect(jsonPath("$.data.page").value(1))
			.andExpect(jsonPath("$.data.hasNext").value(false))
			.andExpect(jsonPath("$.data.guide").doesNotExist())
			.andExpect(jsonPath("$.data.addresses[0].roadAddress").value("서울특별시 강남구 테헤란로 152"))
			.andExpect(jsonPath("$.data.addresses[0].dong").value("역삼동"))
			.andExpect(jsonPath("$.data.addresses[0].buildingName").value("강남파이낸스센터"))
			.andExpect(jsonPath("$.data.addresses[0].zipCode").value("06236"))
			.andExpect(jsonPath("$.data.addresses[0].addressKey").value("1168010100-116803122010-0-152-0"));
	}

	@Test
	void 남은_결과가_있으면_hasNext가_true다() throws Exception {
		given(jusoClient.search("테헤란로", 2, 10)).willReturn(new JusoSearchResult(25, List.of(GANGNAM_FINANCE), null));
		given(jusoClient.search("테헤란로", 3, 10)).willReturn(new JusoSearchResult(25, List.of(GANGNAM_FINANCE), null));

		search("테헤란로", 2).andExpect(jsonPath("$.data.hasNext").value(true));
		search("테헤란로", 3).andExpect(jsonPath("$.data.hasNext").value(false));
	}

	@Test
	void 검색어가_2자_미만이면_행안부를_부르지_않고_빈_결과다() throws Exception {
		search("강", 1)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalCount").value(0))
			.andExpect(jsonPath("$.data.addresses", empty()));
		mockMvc.perform(get("/api/addresses")).andExpect(status().isOk());
		search("   ", 1).andExpect(status().isOk());

		verifyNoInteractions(jusoClient);
	}

	@Test
	void 검색어를_고쳐야_하면_안내_문구를_돌려준다() throws Exception {
		given(jusoClient.search("서울", 1, 10)).willReturn(JusoSearchResult.guide("주소를 상세히 입력해 주시기 바랍니다."));

		search("서울", 1)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.addresses", empty()))
			.andExpect(jsonPath("$.data.guide").value("주소를 상세히 입력해 주시기 바랍니다."));
	}

	@Test
	void 행안부를_쓸_수_없으면_503이다() throws Exception {
		given(jusoClient.search(anyString(), anyInt(), anyInt()))
			.willThrow(new AddressException(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE));

		search("테헤란로", 1)
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("ADDRESS_503"))
			.andExpect(jsonPath("$.message").value("주소 검색을 잠시 사용할 수 없습니다. 잠시 후 다시 시도해 주세요."));
	}

	@Test
	void 페이지가_범위를_벗어나면_400이다() throws Exception {
		search("테헤란로", 0)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("page는 1 이상이어야 합니다."));
		search("테헤란로", 101).andExpect(status().isBadRequest());

		verifyNoInteractions(jusoClient);
	}

	@Test
	void 페이지를_보내지_않으면_1페이지다() throws Exception {
		given(jusoClient.search("테헤란로", 1, 10)).willReturn(new JusoSearchResult(0, List.of(), null));

		mockMvc.perform(get("/api/addresses").param("query", "테헤란로")).andExpect(status().isOk());

		verify(jusoClient).search("테헤란로", 1, 10);
	}

	private ResultActions search(String query, int page) throws Exception {
		return mockMvc.perform(get("/api/addresses").param("query", query).param("page", String.valueOf(page)));
	}
}
