package com.hoesikday.backend.support;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse;
import com.hoesikday.backend.route.client.KakaoTransitClient;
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
 * 통합 테스트용 가짜 카카오 대중교통 API. 요청 위치를 기록하고 정해 둔 경로로 응답.
 * failNext()는 다음 한 번, failAlways()는 reset() 전까지 매번 카카오 장애(503) 발생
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

		/** 모든 출발·도착에 같은 경로로 응답 */
		public void respondWith(List<KakaoTransitApiResponse.Route> routes) {
			List<KakaoTransitApiResponse.Route> copy = List.copyOf(routes);
			this.responder = call -> copy;
		}

		/** 출발·도착마다 다른 경로로 응답 */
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
