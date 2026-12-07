package com.hoesikday.backend.support;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.client.JusoCoordClient;
import com.hoesikday.backend.address.client.UtmkPoint;
import com.hoesikday.backend.address.config.JusoProperties;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;

/**
 * 통합 테스트에서 행안부 좌표제공 API 대신 쓰는 가짜. 실제 API를 부르지 않고, 승인키 없이도 테스트가 돈다.
 * {@link com.hoesikday.backend.TestcontainersConfiguration}이 불러오므로 모든 통합 테스트에 적용된다.
 * <p>
 * 좌표는 실제 응답(UTM-K)이라, 위도·경도 변환(PostGIS)까지 실제와 같게 확인할 수 있다.
 * 강남(테헤란로 152) → (37.50002, 127.03651)
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeJusoCoordConfiguration {

	/** 테헤란로 152 실제 응답 좌표 */
	public static final UtmkPoint GANGNAM_UTMK = new UtmkPoint(959031.8590521666, 1944629.8898794334);

	@Bean
	@Primary
	FakeJusoCoordClient fakeJusoCoordClient() {
		return new FakeJusoCoordClient();
	}

	/** 식별값마다 정해진 좌표를 돌려주고, 몇 번 불렸는지 센다 (저장된 좌표를 다시 쓰는지 확인용) */
	public static class FakeJusoCoordClient extends JusoCoordClient {

		private static final Map<String, UtmkPoint> POINTS = Map.of(
			TestAddresses.GANGNAM_KEY, GANGNAM_UTMK,
			TestAddresses.YEOKSAM_KEY, new UtmkPoint(957500.0, 1944200.0),
			TestAddresses.PANGYO_KEY, new UtmkPoint(961000.0, 1934000.0),
			TestAddresses.JEONGJA_KEY, new UtmkPoint(960000.0, 1932000.0));

		private final AtomicInteger calls = new AtomicInteger();

		FakeJusoCoordClient() {
			super(RestClient.create(), new JusoProperties("http://unused", null, null, Duration.ofSeconds(1),
				Duration.ofSeconds(1)));
		}

		@Override
		public Optional<UtmkPoint> find(BuildingKey key) {
			calls.incrementAndGet();
			if (TestAddresses.DOWN_KEY.equals(key.value())) {
				throw new AddressException(AddressErrorCode.ADDRESS_LOCATION_UNAVAILABLE);
			}
			if (TestAddresses.NO_COORD_KEY.equals(key.value())) {
				return Optional.empty();
			}
			// 목록에 없는 식별값도 강남 좌표로 둔다 (주소 문자열만 다른 테스트가 많다)
			return Optional.of(POINTS.getOrDefault(key.value(), GANGNAM_UTMK));
		}

		public int calls() {
			return calls.get();
		}

		public void resetCalls() {
			calls.set(0);
		}
	}
}
