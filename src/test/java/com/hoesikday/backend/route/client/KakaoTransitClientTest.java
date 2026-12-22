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
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 카카오 대중교통 경로 조회 호출을 가짜 서버로 확인한다. 응답은 실제 응답(2026-12-17)을 줄인 것이다. */
@ExtendWith(OutputCaptureExtension.class)
class KakaoTransitClientTest {

	private static final String BASE_URL = "https://kakao.test";
	private static final String KEY = "secret-rest-api-key";
	private static final LatLng OFFICE = new LatLng(37.5001, 127.0365);
	private static final LatLng IFC = new LatLng(37.5253, 126.9255);
	/** x = 경도, y = 위도 */
	private static final String URL = BASE_URL + KakaoTransitClient.PATH
		+ "?start_x=127.0365&start_y=37.5001&end_x=126.9255&end_y=37.5253";

	private static final String OK_RESPONSE = """
		{"status":"OK","properties":{"total":1,"bus":0,"subway":1,"busAndSubway":0,
		"landingURL":"https://map.kakao.com/link/by/traffic/x,37.5001,127.0365/y,37.5253,126.9255"},
		"routes":[{"properties":{"type":"SUBWAY","totalDistance":12446,"totalTime":3029,"transfers":0,
		"fare":{"value":1650}},"steps":[{"properties":{"guidance":"9호선 (언주 > 여의도)","type":"SUBWAY",
		"distance":10900,"time":1430,"stops":[{"name":"언주"},{"name":"신논현"},{"name":"여의도"}],
		"vehicles":[{"name":"9호선","type":"일반"}]},"path":{"points":[[127.03397085,37.50733551],
		[126.92466104,37.52117015]]}}]}]}""";

	private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@Test
	void 경로를_읽고_키는_URL이_아닌_헤더로_보낸다() {
		// requestTo가 정확히 같아야 하므로, 키가 쿼리에 붙으면 실패한다
		server.expect(requestTo(URL))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header("Authorization", "KakaoAK " + KEY))
			.andRespond(withSuccess(OK_RESPONSE, MediaType.APPLICATION_JSON));

		List<KakaoTransitApiResponse.Route> routes = client(KEY).find(OFFICE, IFC);

		server.verify();
		assertThat(routes).hasSize(1);
		KakaoTransitApiResponse.Route route = routes.getFirst();
		assertThat(route.properties().type()).isEqualTo("SUBWAY");
		assertThat(route.properties().totalTime()).isEqualTo(3029);
		assertThat(route.properties().fare().value()).isEqualTo(1650);
		KakaoTransitApiResponse.StepProperties step = route.steps().getFirst().properties();
		assertThat(step.vehicles().getFirst().name()).isEqualTo("9호선");
		assertThat(step.stops()).extracting(KakaoTransitApiResponse.Stop::name).containsExactly("언주", "신논현", "여의도");
		assertThat(route.steps().getFirst().path().points().getFirst()).containsExactly(127.03397085, 37.50733551);
	}

	@Test
	void 경로가_없다는_상태는_빈_목록이다() {
		for (String status : List.of("NO_RESULTS", "EQUAL_POINTS", "STARTNODES_NULL", "ENDNODES_NULL")) {
			server.expect(requestTo(URL)).andRespond(withSuccess("{\"status\":\"" + status + "\"}",
				MediaType.APPLICATION_JSON));
		}

		KakaoTransitClient client = client(KEY);
		for (int i = 0; i < 4; i++) {
			assertThat(client.find(OFFICE, IFC)).isEmpty();
		}
		server.verify();
	}

	@Test
	void 잘못된_요청이나_형식이_다른_응답은_503이다() {
		server.expect(requestTo(URL)).andRespond(withSuccess("{\"status\":\"INVALID_REQUEST\"}",
			MediaType.APPLICATION_JSON));
		server.expect(requestTo(URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

		KakaoTransitClient client = client(KEY);
		assertUnavailable(() -> client.find(OFFICE, IFC));
		assertUnavailable(() -> client.find(OFFICE, IFC));
	}

	@Test
	void 키_문제와_한도_초과는_503이고_로그에_키가_남지_않는다(CapturedOutput output) {
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
			.contentType(MediaType.APPLICATION_JSON)
			.body("{\"errorType\":\"AccessDeniedError\",\"message\":\"wrong appKey format\"}"));
		server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
			.contentType(MediaType.APPLICATION_JSON)
			.body("{\"code\":-10,\"msg\":\"API limit has been exceeded.\"}"));

		KakaoTransitClient client = client(KEY);
		assertUnavailable(() -> client.find(OFFICE, IFC));
		assertUnavailable(() -> client.find(OFFICE, IFC));
		assertThat(output).contains("카카오 대중교통 API 오류 응답: 401", "API limit has been exceeded").doesNotContain(KEY);
	}

	@Test
	void 시간_초과면_503이고_로그에_키가_남지_않는다(CapturedOutput output) {
		server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertUnavailable(() -> client(KEY).find(OFFICE, IFC));
		assertThat(output).contains("카카오 대중교통 API 호출 실패").doesNotContain(KEY);
	}

	@Test
	void 키가_없으면_부르지_않고_503이다() {
		assertUnavailable(() -> client(" ").find(OFFICE, IFC));
		assertUnavailable(() -> client(null).find(OFFICE, IFC));
		server.verify();
	}

	private KakaoTransitClient client(String restApiKey) {
		KakaoMapProperties properties = new KakaoMapProperties(BASE_URL, restApiKey, Duration.ofSeconds(1),
			Duration.ofSeconds(1));
		return new KakaoTransitClient(builder.build(), properties);
	}

	private static void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
		assertThatThrownBy(call)
			.isInstanceOf(RouteException.class)
			.extracting("errorCode").isEqualTo(RouteErrorCode.ROUTE_UNAVAILABLE);
	}
}
