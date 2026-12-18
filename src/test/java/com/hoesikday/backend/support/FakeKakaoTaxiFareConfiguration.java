package com.hoesikday.backend.support;

import com.hoesikday.backend.route.client.KakaoTaxiFareClient;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.config.KakaoMapProperties;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;

/**
 * 통합 테스트에서 카카오모빌리티 택시 요금 대신 쓰는 가짜. 실제 API를 부르지 않는다.
 * {@link com.hoesikday.backend.TestcontainersConfiguration}이 불러오므로 모든 통합 테스트에 적용된다.
 * <p>
 * 받은 출발·도착·출발 시각을 기록하고 정해 둔 요금(기본 {@value #DEFAULT_FARE}원)을 준다. {@link #failAlways()} 하면
 * {@link #reset()} 전까지 매번 카카오 장애(503)를 낸다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeKakaoTaxiFareConfiguration {

	public static final int DEFAULT_FARE = 18_600;

	@Bean
	@Primary
	FakeKakaoTaxiFareClient fakeKakaoTaxiFareClient() {
		return new FakeKakaoTaxiFareClient();
	}

	public record Call(LatLng from, LatLng to, LocalDateTime departure) {
	}

	public static class FakeKakaoTaxiFareClient extends KakaoTaxiFareClient {

		private final List<Call> calls = new CopyOnWriteArrayList<>();
		private volatile int fare = DEFAULT_FARE;
		private volatile boolean failAlways;

		public FakeKakaoTaxiFareClient() {
			super(RestClient.create(), new KakaoMapProperties("http://unused", null, Duration.ofSeconds(1),
				Duration.ofSeconds(1)));
		}

		@Override
		public int taxiFare(LatLng from, LatLng to, LocalDateTime departure) {
			calls.add(new Call(from, to, departure));
			if (failAlways) {
				throw new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
			}
			return fare;
		}

		public void respondWith(int fare) {
			this.fare = fare;
		}

		public void failAlways() {
			this.failAlways = true;
		}

		public List<Call> calls() {
			return List.copyOf(calls);
		}

		public void reset() {
			calls.clear();
			fare = DEFAULT_FARE;
			failAlways = false;
		}
	}
}
