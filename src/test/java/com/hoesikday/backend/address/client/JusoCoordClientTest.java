package com.hoesikday.backend.address.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.hoesikday.backend.address.config.JusoProperties;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 행안부 좌표제공 API 호출을 가짜 서버로 확인한다. 응답 예시는 실제 API 응답(2026-12-07)에서 가져왔다. */
@ExtendWith(OutputCaptureExtension.class)
class JusoCoordClientTest {

	private static final String BASE_URL = "https://juso.test";
	private static final String COORD_URL = BASE_URL + JusoCoordClient.COORD_PATH;
	private static final String KEY = "secret-coord-key";
	private static final BuildingKey GANGNAM = new BuildingKey("1168010100", "116803122010", "0", "152", "0");

	private static final String OK_RESPONSE = """
		{"results":{"common":{"errorMessage":"정상","errorCode":"0","totalCount":"1"},"juso":[{"rnMgtSn":"116803122010",
		"entY":"1944629.8898794334","entX":"959031.8590521666","buldSlno":"0","buldMnnm":"152",
		"bdMgtSn":"1168010100107370000023659","udrtYn":"0","admCd":"1168010100","bdNm":"강남파이낸스센터"}]}}""";

	private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@Test
	void 좌표를_읽고_승인키와_식별값은_URL이_아닌_본문으로_보낸다() {
		// requestTo가 쿼리 없는 주소와 정확히 같아야 하므로, 키가 URL에 붙으면 실패한다
		server.expect(requestTo(COORD_URL))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().formDataContains(Map.of(
				"confmKey", KEY, "admCd", "1168010100", "rnMgtSn", "116803122010", "udrtYn", "0",
				"buldMnnm", "152", "buldSlno", "0", "resultType", "json")))
			.andRespond(withSuccess(OK_RESPONSE, MediaType.APPLICATION_JSON));

		assertThat(client(KEY).find(GANGNAM)).contains(new UtmkPoint(959031.8590521666, 1944629.8898794334));
		server.verify();
	}

	@Test
	void 결과가_없거나_좌표가_비었거나_식별값_오류면_빈_값이다() {
		server.expect(requestTo(COORD_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"정상","errorCode":"0","totalCount":"0"},"juso":[]}}""",
			MediaType.APPLICATION_JSON));
		server.expect(requestTo(COORD_URL)).andRespond(withSuccess(
			OK_RESPONSE.replace("\"entX\":\"959031.8590521666\"", "\"entX\":\"\""), MediaType.APPLICATION_JSON));
		server.expect(requestTo(COORD_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"행정구역코드가 잘못되었습니다.","errorCode":"E0005","totalCount":"0"},
			"juso":null}}""", MediaType.APPLICATION_JSON));

		JusoCoordClient client = client(KEY);
		assertThat(client.find(GANGNAM)).isEmpty();
		assertThat(client.find(GANGNAM)).isEmpty();
		assertThat(client.find(GANGNAM)).isEmpty();
	}

	@Test
	void 승인키_문제와_시스템_오류는_503이다() {
		server.expect(requestTo(COORD_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"승인되지 않은 KEY 입니다.","errorCode":"E0001","totalCount":"0"},
			"juso":null}}""", MediaType.APPLICATION_JSON));
		server.expect(requestTo(COORD_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"시스템 에러","errorCode":"-999","totalCount":"0"},"juso":null}}""",
			MediaType.APPLICATION_JSON));

		JusoCoordClient client = client(KEY);
		assertUnavailable(() -> client.find(GANGNAM));
		assertUnavailable(() -> client.find(GANGNAM));
	}

	@Test
	void 시간_초과면_503이고_로그에_승인키가_남지_않는다(CapturedOutput output) {
		server.expect(requestTo(COORD_URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertUnavailable(() -> client(KEY).find(GANGNAM));
		assertThat(output).contains("좌표제공 API 호출 실패").doesNotContain(KEY);
	}

	@Test
	void 승인키가_없으면_부르지_않고_503이다() {
		assertUnavailable(() -> client(" ").find(GANGNAM));
		server.verify();
	}

	private JusoCoordClient client(String coordKey) {
		JusoProperties properties = new JusoProperties(BASE_URL, "search-key", coordKey, Duration.ofSeconds(1),
			Duration.ofSeconds(1));
		return new JusoCoordClient(builder.build(), properties);
	}

	private static void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
		assertThatThrownBy(call)
			.isInstanceOf(AddressException.class)
			.extracting("errorCode").isEqualTo(AddressErrorCode.ADDRESS_LOCATION_UNAVAILABLE);
	}
}
