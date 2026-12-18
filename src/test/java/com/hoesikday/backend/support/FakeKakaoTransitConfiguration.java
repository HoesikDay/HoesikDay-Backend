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
import java.util.function.Function;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;

/**
 * 통합 테스트에서 카카오 대중교통 경로 조회 대신 쓰는 가짜. 실제 API를 부르지 않고(무료 한도를 쓰지 않고), 키 없이도 테스트가 돈다.
 * {@link com.hoesikday.backend.TestcontainersConfiguration}이 불러오므로 모든 통합 테스트에 적용된다.
 * <p>
 * 받은 출발·도착 위치를 기록하고, 정해 둔 경로를 돌려준다. {@link #failNext()} 하면 다음 한 번은, {@link #failAlways()} 하면
 * {@link #reset()} 전까지 매번 카카오 장애(503)를 낸다.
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
		private volatile Function<Call, List<KakaoTransitApiResponse.Route>> responder = call -> List.of();
		private volatile boolean failNext;
		private volatile boolean failAlways;

		public FakeKakaoTransitClient() {
			super(RestClient.create(), new KakaoMapProperties("http://unused", null, Duration.ofSeconds(1),
				Duration.ofSeconds(1)));
		}

		@Override
		public List<KakaoTransitApiResponse.Route> find(LatLng from, LatLng to) {
			Call call = new Call(from, to);
			calls.add(call);
			if (failAlways) {
				throw new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
			}
			if (failNext) {
				failNext = false;
				throw new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
			}
			return responder.apply(call);
		}

		/** 어느 출발·도착이든 같은 경로를 준다 */
		public void respondWith(List<KakaoTransitApiResponse.Route> routes) {
			List<KakaoTransitApiResponse.Route> copy = List.copyOf(routes);
			this.responder = call -> copy;
		}

		/** 출발·도착마다 다른 경로를 준다 */
		public void respondWith(Function<Call, List<KakaoTransitApiResponse.Route>> responder) {
			this.responder = responder;
		}

		public void failNext() {
			this.failNext = true;
		}

		public void failAlways() {
			this.failAlways = true;
		}

		public List<Call> calls() {
			return List.copyOf(calls);
		}

		public void reset() {
			calls.clear();
			responder = call -> List.of();
			failNext = false;
			failAlways = false;
		}
	}
}
