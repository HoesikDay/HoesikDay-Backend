package com.hoesikday.backend.address.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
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

/** 행안부 도로명주소 검색 API 호출을 가짜 서버로 확인한다. 응답 예시는 실제 API 응답에서 가져왔다. */
@ExtendWith(OutputCaptureExtension.class)
class JusoClientTest {

	private static final String BASE_URL = "https://juso.test";
	private static final String SEARCH_URL = BASE_URL + JusoClient.SEARCH_PATH;
	private static final String KEY = "secret-search-key";

	private static final String OK_RESPONSE = """
		{"results":{"common":{"countPerPage":"10","errorMessage":"정상","errorCode":"0","totalCount":"1","currentPage":"1"},
		"juso":[{"siNm":"서울특별시","lnbrMnnm":"737","bdKdcd":"0","jibunAddr":"서울특별시 강남구 역삼동 737 강남파이낸스센터",
		"buldSlno":"0","bdMgtSn":"1168010100107370000023659","zipNo":"06236","roadAddr":"서울특별시 강남구 테헤란로 152 (역삼동)",
		"admCd":"1168010100","liNm":"","bdNm":"강남파이낸스센터","mtYn":"0","rnMgtSn":"116803122010","roadAddrPart2":" (역삼동)",
		"sggNm":"강남구","buldMnnm":"152","roadAddrPart1":"서울특별시 강남구 테헤란로 152","emdNm":"역삼동","lnbrSlno":"0",
		"engAddr":"152 Teheran-ro, Gangnam-gu, Seoul","udrtYn":"0","rn":"테헤란로","detBdNmList":"","emdNo":"01"}]}}""";

	private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@Test
	void 검색_결과를_읽고_승인키는_URL이_아닌_본문으로_보낸다() {
		// requestTo가 쿼리 없는 주소와 정확히 같아야 하므로, 키가 URL에 붙으면 실패한다
		server.expect(requestTo(SEARCH_URL))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().formDataContains(Map.of(
				"confmKey", KEY, "keyword", "테헤란로 152", "currentPage", "2", "countPerPage", "10", "resultType", "json")))
			.andRespond(withSuccess(OK_RESPONSE, MediaType.APPLICATION_JSON));

		JusoSearchResult result = client(KEY).search("테헤란로 152", 2, 10);

		server.verify();
		assertThat(result.totalCount()).isEqualTo(1);
		assertThat(result.guide()).isNull();
		assertThat(result.addresses()).containsExactly(new JusoAddress(
			"서울특별시 강남구 테헤란로 152",
			"서울특별시 강남구 역삼동 737 강남파이낸스센터",
			"역삼동",
			"강남파이낸스센터",
			"06236",
			new BuildingKey("1168010100", "116803122010", "0", "152", "0")));
	}

	@Test
	void 건물명이_없으면_null이다() {
		server.expect(requestTo(SEARCH_URL))
			.andRespond(withSuccess(OK_RESPONSE.replace("\"bdNm\":\"강남파이낸스센터\"", "\"bdNm\":\"\""),
				MediaType.APPLICATION_JSON));

		assertThat(client(KEY).search("테헤란로 152", 1, 10).addresses().getFirst().buildingName()).isNull();
	}

	@Test
	void 결과가_없으면_빈_목록이다() {
		server.expect(requestTo(SEARCH_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"정상","errorCode":"0","totalCount":"0","currentPage":"1"},"juso":[]}}""",
			MediaType.APPLICATION_JSON));

		JusoSearchResult result = client(KEY).search("없는도로 999", 1, 10);

		assertThat(result.totalCount()).isZero();
		assertThat(result.addresses()).isEmpty();
	}

	@Test
	void 검색어_문제는_예외가_아니라_안내_문구로_돌려준다() {
		server.expect(requestTo(SEARCH_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"주소를 상세히 입력해 주시기 바랍니다.","errorCode":"E0006","totalCount":"0"},
			"juso":null}}""", MediaType.APPLICATION_JSON));

		JusoSearchResult result = client(KEY).search("서울", 1, 10);

		assertThat(result.guide()).isEqualTo("주소를 상세히 입력해 주시기 바랍니다.");
		assertThat(result.addresses()).isEmpty();
	}

	@Test
	void 승인키_문제는_503이다() {
		server.expect(requestTo(SEARCH_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"승인되지 않은 KEY 입니다.","errorCode":"E0001","totalCount":"0"},
			"juso":null}}""", MediaType.APPLICATION_JSON));

		assertUnavailable(() -> client(KEY).search("테헤란로", 1, 10));
	}

	@Test
	void 행안부_시스템_오류는_503이다() {
		server.expect(requestTo(SEARCH_URL)).andRespond(withSuccess("""
			{"results":{"common":{"errorMessage":"시스템 에러","errorCode":"-999","totalCount":"0"},"juso":null}}""",
			MediaType.APPLICATION_JSON));

		assertUnavailable(() -> client(KEY).search("테헤란로", 1, 10));
	}

	@Test
	void HTTP_오류는_503이다() {
		server.expect(requestTo(SEARCH_URL)).andRespond(withServerError());

		assertUnavailable(() -> client(KEY).search("테헤란로", 1, 10));
	}

	@Test
	void 시간_초과는_503이고_로그에_승인키가_남지_않는다(CapturedOutput output) {
		server.expect(requestTo(SEARCH_URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertUnavailable(() -> client(KEY).search("테헤란로", 1, 10));
		assertThat(output).contains("주소 검색 API 호출 실패").doesNotContain(KEY);
	}

	@Test
	void 승인키가_없으면_호출하지_않고_503이다() {
		assertUnavailable(() -> client("").search("테헤란로", 1, 10));
		assertUnavailable(() -> client(null).search("테헤란로", 1, 10));

		server.verify();
	}

	private JusoClient client(String searchKey) {
		JusoProperties properties = new JusoProperties(BASE_URL, searchKey, null,
			Duration.ofSeconds(1), Duration.ofSeconds(1));
		return new JusoClient(builder.build(), properties);
	}

	private static void assertUnavailable(Runnable call) {
		assertThatThrownBy(call::run)
			.isInstanceOf(AddressException.class)
			.extracting(e -> ((AddressException) e).getErrorCode())
			.isEqualTo(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE);
	}
}
