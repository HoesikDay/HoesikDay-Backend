package com.hoesikday.backend.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import com.hoesikday.backend.address.service.AddressLocator;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.support.FakeJusoCoordConfiguration.FakeJusoCoordClient;
import com.hoesikday.backend.support.TestAddresses;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Point;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 주소 좌표 캐시. 다른 테스트는 캐시를 끄고 돌므로(application-default.yaml) 여기서만 운영과 같은 Caffeine으로 켠다.
 * 캐시는 테스트끼리 공유되므로 매번 비운다.
 */
@SpringBootTest(properties = "spring.cache.type=caffeine")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AddressCoordCacheTest {

	private static final Offset<Double> NEAR = Offset.offset(0.00001);

	@Autowired
	private AddressLocator addressLocator;

	@Autowired
	private FakeJusoCoordClient fakeJusoCoordClient;

	@Autowired
	private CacheManager cacheManager;

	@Autowired
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		cacheManager.getCache(CacheConfig.ADDRESS_COORD).clear();
		fakeJusoCoordClient.resetCalls();
	}

	@Test
	void 같은_주소를_다시_찾으면_행안부를_다시_부르지_않고_같은_좌표를_준다() {
		Point first = addressLocator.locate(TestAddresses.GANGNAM_KEY);
		Point second = addressLocator.locate(TestAddresses.GANGNAM_KEY);

		assertThat(fakeJusoCoordClient.calls()).isEqualTo(1);
		assertThat(GeoPoints.latitude(second)).isCloseTo(37.50002, NEAR);
		assertThat(GeoPoints.longitude(second)).isCloseTo(127.03651, NEAR);
		assertThat(second.equalsExact(first)).isTrue();
		// 꺼낼 때마다 새 Point: 한 요청이 Point를 바꿔도 다른 요청에 퍼지지 않는다
		assertThat(second).isNotSameAs(first);
	}

	@Test
	void 앞뒤_공백만_다른_식별값도_같은_주소로_본다() {
		addressLocator.locate(TestAddresses.GANGNAM_KEY);
		addressLocator.locate("  " + TestAddresses.GANGNAM_KEY + " ");

		assertThat(fakeJusoCoordClient.calls()).isEqualTo(1);
	}

	@Test
	void 주소가_다르면_따로_찾는다() {
		addressLocator.locate(TestAddresses.GANGNAM_KEY);
		addressLocator.locate(TestAddresses.YEOKSAM_KEY);
		addressLocator.locate(TestAddresses.YEOKSAM_KEY);

		assertThat(fakeJusoCoordClient.calls()).isEqualTo(2);
	}

	@Test
	void 좌표가_없으면_캐시하지_않고_다음에_다시_부른다() {
		for (int i = 0; i < 2; i++) {
			assertThatThrownBy(() -> addressLocator.locate(TestAddresses.NO_COORD_KEY))
				.isInstanceOf(AddressException.class)
				.extracting("errorCode").isEqualTo(AddressErrorCode.ADDRESS_NOT_LOCATABLE);
		}
		assertThat(fakeJusoCoordClient.calls()).isEqualTo(2);
	}

	@Test
	void 행안부_장애는_캐시하지_않고_다음에_다시_부른다() {
		for (int i = 0; i < 2; i++) {
			assertThatThrownBy(() -> addressLocator.locate(TestAddresses.DOWN_KEY))
				.isInstanceOf(AddressException.class)
				.extracting("errorCode").isEqualTo(AddressErrorCode.ADDRESS_LOCATION_UNAVAILABLE);
		}
		assertThat(fakeJusoCoordClient.calls()).isEqualTo(2);
	}

	@Test
	void 회식_만들기_단계_가게_검색은_검색어와_페이지가_바뀌어도_행안부를_한_번만_부른다() throws Exception {
		searchNearAddress("곱창", 1);
		searchNearAddress("곱창", 2);
		searchNearAddress("삼겹살", 1);

		assertThat(fakeJusoCoordClient.calls()).isEqualTo(1);
	}

	@Test
	void 캐시를_켜도_오류_응답은_그대로다() throws Exception {
		mockMvc.perform(get("/api/restaurants").param("addressKey", TestAddresses.NO_COORD_KEY).param("query", "곱창"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ADDRESS_400_2"));
		mockMvc.perform(get("/api/restaurants").param("addressKey", TestAddresses.DOWN_KEY).param("query", "곱창"))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("ADDRESS_503_2"));
	}

	private void searchNearAddress(String query, int page) throws Exception {
		mockMvc.perform(get("/api/restaurants")
				.param("addressKey", TestAddresses.GANGNAM_KEY)
				.param("query", query)
				.param("page", String.valueOf(page)))
			.andExpect(status().isOk());
	}
}
