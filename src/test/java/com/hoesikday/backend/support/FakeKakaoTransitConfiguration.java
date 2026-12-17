package com.hoesikday.backend.support;

import com.hoesikday.backend.route.client.KakaoTransitApiResponse;
import com.hoesikday.backend.route.client.KakaoTransitClient;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.config.KakaoMapProperties;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;

/**
 * 통합 테스트에서 카카오 대중교통 경로 조회 대신 쓰는 가짜. 실제 API를 부르지 않고(무료 한도를 쓰지 않고), 키 없이도 테스트가 돈다.
 * {@link com.hoesikday.backend.TestcontainersConfiguration}이 불러오므로 모든 통합 테스트에 적용된다.
 * <p>
 * 받은 출발·도착 위치를 기록하고, 정해 둔 경로를 돌려준다. {@link #failNext()} 하면 다음 한 번은 카카오 장애(503)를 낸다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeKakaoTransitConfiguration {

	@Bean
	@Primary
	FakeKakaoTransitClient fakeKakaoTransitClient() {
		return new FakeKakaoTransitClient();
	}

	public record Call(LatLng from, LatLng to) {
	}

	public static class FakeKakaoTransitClient extends KakaoTransitClient {

		private final List<Call> calls = new CopyOnWriteArrayList<>();
		private volatile List<KakaoTransitApiResponse.Route> routes = List.of();
		private volatile boolean failNext;

		FakeKakaoTransitClient() {
			super(RestClient.create(), new KakaoMapProperties("http://unused", null, Duration.ofSeconds(1),
				Duration.ofSeconds(1)));
		}

		@Override
		public List<KakaoTransitApiResponse.Route> find(LatLng from, LatLng to) {
			calls.add(new Call(from, to));
			if (failNext) {
				failNext = false;
				throw new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
			}
			return routes;
		}

		public void respondWith(List<KakaoTransitApiResponse.Route> routes) {
			this.routes = List.copyOf(routes);
		}

		public void failNext() {
			this.failNext = true;
		}

		public List<Call> calls() {
			return List.copyOf(calls);
		}

		public void reset() {
			calls.clear();
			routes = List.of();
			failNext = false;
		}
	}
}
