package com.hoesikday.backend.route.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.config.KakaoMapProperties;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.LocalDateTime;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 카카오모빌리티 미래 운행 정보 길찾기 호출을 가짜 서버로 확인한다. 응답은 실제 응답(2026-12-18, 강남역 → 마포구청)이다. */
@ExtendWith(OutputCaptureExtension.class)
class KakaoTaxiFareClientTest {

	private static final String BASE_URL = "https://navi.test";
	private static final String KEY = "secret-rest-api-key";
	private static final LatLng GANGNAM = new LatLng(37.4979, 127.0276);
	private static final LatLng MAPO = new LatLng(37.5663, 126.9015);
	private static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 19, 23, 0);
	/** 좌표는 "경도,위도" 순서다 */
	private static final String URL = BASE_URL + KakaoTaxiFareClient.PATH
		+ "?origin=127.0276,37.4979&destination=126.9015,37.5663&departure_time=202612192300&summary=true";

	private static final String OK_RESPONSE = """
		{"trans_id":"01a287ae07b97f1299c1f8d72d6ca96e","routes":[{"result_code":0,"result_msg":"길찾기 성공",
		"summary":{"origin":{"name":"","x":127.02759129515296,"y":37.49789587828953},
		"destination":{"name":"","x":126.9014974255216,"y":37.566296908850575},"waypoints":[],"priority":"RECOMMEND",
		"fare":{"taxi":18600,"toll":0},"distance":19111,"duration":1442},
		"sections":[{"distance":19111,"duration":1442}]}]}""";

	private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@Test
	void 출발_시각을_넣어_택시_요금을_읽고_키는_헤더로_보낸다() {
		server.expect(requestTo(URL))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header("Authorization", "KakaoAK " + KEY))
			.andRespond(withSuccess(OK_RESPONSE, MediaType.APPLICATION_JSON));

		int fare = client(KEY).taxiFare(GANGNAM, MAPO, DEPARTURE);

		server.verify();
		assertThat(fare).isEqualTo(18_600);
	}

	@Test
	void 길찾기_결과가_실패면_503이다() {
		server.expect(requestTo(URL)).andRespond(withSuccess(
			"{\"routes\":[{\"result_code\":104,\"result_msg\":\"출발지와 도착지가 5 m 이내로 설정된 경우 경로를 탐색할 수 없음\"}]}",
			MediaType.APPLICATION_JSON));

		assertUnavailable(() -> client(KEY).taxiFare(GANGNAM, MAPO, DEPARTURE));
	}

	@Test
	void 키_문제와_오류_응답은_503이고_로그에_키가_남지_않는다(CapturedOutput output) {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
			.body("{\"code\":-401,\"msg\":\"wrong appKey\"}").contentType(MediaType.APPLICATION_JSON));

		assertUnavailable(() -> client(KEY).taxiFare(GANGNAM, MAPO, DEPARTURE));
		assertThat(output).contains("401").doesNotContain(KEY);
	}

	@Test
	void 시간_초과면_503이고_로그에_키가_남지_않는다(CapturedOutput output) {
		server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertUnavailable(() -> client(KEY).taxiFare(GANGNAM, MAPO, DEPARTURE));
		assertThat(output).doesNotContain(KEY);
	}

	@Test
	void 키가_없으면_부르지_않고_503이다() {
		assertUnavailable(() -> client(" ").taxiFare(GANGNAM, MAPO, DEPARTURE));
		server.verify();
	}

	private KakaoTaxiFareClient client(String key) {
		return new KakaoTaxiFareClient(builder.build(),
			new KakaoMapProperties(BASE_URL, key, Duration.ofSeconds(1), Duration.ofSeconds(1)));
	}

	private static void assertUnavailable(ThrowingCallable call) {
		assertThatThrownBy(call)
			.isInstanceOf(RouteException.class)
			.extracting(e -> ((RouteException) e).getErrorCode())
			.isEqualTo(RouteErrorCode.ROUTE_UNAVAILABLE);
	}
}
