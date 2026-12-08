package com.hoesikday.backend.transit.kric;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** KRIC API 응답 해석을 가짜 서버(MockRestServiceServer)로 확인한다. 실제 API는 부르지 않는다 */
class KricClientTest {

	private static final String BASE_URL = "https://kric.example.test";

	/** 빠르게 연달아 부르면 200 응답에 이런 GIF가 온다 */
	private static final String GIF_PAGE = "GIF89a;P  !XMP DataXMP";

	private static final KricRouteStation CITY_HALL = new KricRouteStation("S1", "2", "201", "시청", 1);

	private MockRestServiceServer server;

	private KricClient client(String serviceKey, int maxAttempts) {
		KricApiProperties properties = new KricApiProperties(BASE_URL, serviceKey, Duration.ofSeconds(1),
			Duration.ofSeconds(1), Duration.ZERO, maxAttempts);
		RestClient.Builder builder = KricClientConfig.builder(properties);
		server = MockRestServiceServer.bindTo(builder).build();
		return new KricClient(builder.build(), properties, JsonMapper.builder().build());
	}

	@Test
	void 노선의_역_목록을_읽고_서비스_키의_특수문자를_인코딩한다() {
		KricClient client = client("$2a$10$ab/cd.ef", 1);
		server.expect(requestTo(allOf(
				containsString("/openapi/trainUseInfo/subwayRouteInfo"),
				containsString("serviceKey=%242a%2410%24ab%2Fcd.ef"),
				containsString("format=json"),
				containsString("mreaWideCd=01"),
				containsString("lnCd=2"))))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess("""
				{"header":{"resultCnt":2,"resultCode":"00","resultMsg":"정상 처리되었습니다."},
				 "body":[
				  {"mreaWideCd":"01","routCd":"2","routNm":"2호선","stinConsOrdr":1,"railOprIsttCd":"S1","lnCd":"2","stinCd":"201","stinNm":"시청"},
				  {"mreaWideCd":"01","routCd":"2","routNm":"2호선","stinConsOrdr":2,"railOprIsttCd":"S1","lnCd":"2","stinCd":"243","stinNm":"충정로(경기대입구)"}
				 ]}""", MediaType.APPLICATION_JSON));

		assertThat(client.routeStations("2")).containsExactly(
			CITY_HALL,
			new KricRouteStation("S1", "2", "243", "충정로(경기대입구)", 2));
		server.verify();
	}

	@Test
	void 역의_시각표를_읽고_빈_시각은_null로_둔다() {
		KricClient client = client("key", 1);
		server.expect(requestTo(allOf(
				containsString("/openapi/trainUseInfo/subwayTimetable"),
				containsString("railOprIsttCd=S1"),
				containsString("lnCd=2"),
				containsString("stinCd=201"),
				containsString("dayCd=8"))))
			.andRespond(withSuccess("""
				{"header":{"resultCnt":2,"resultCode":"00","resultMsg":"정상 처리되었습니다."},
				 "body":[
				  {"railOprIsttCd":"S1","trnNo":"2004","dayCd":"8","dayNm":"평일","stinCd":"201","lnCd":"2","arvTm":"053900","dptTm":"053930"},
				  {"railOprIsttCd":"S1","trnNo":"2013","dayCd":"8","dayNm":"평일","stinCd":"201","lnCd":"2","arvTm":null,"dptTm":"053200"}
				 ]}""", MediaType.APPLICATION_JSON));

		assertThat(client.timetable(CITY_HALL, KricDayType.WEEKDAY)).containsExactly(
			new KricStop("2004", "053900", "053930"),
			new KricStop("2013", null, "053200"));
	}

	@Test
	void 데이터가_없으면_빈_목록이다() {
		KricClient client = client("key", 1);
		server.expect(method(HttpMethod.GET)).andRespond(withSuccess("""
			{"header":{"resultCnt":0,"resultCode":"03","resultMsg":"데이터가 없습니다."}}""",
			MediaType.APPLICATION_JSON));

		assertThat(client.timetable(CITY_HALL, KricDayType.HOLIDAY)).isEmpty();
	}

	@Test
	void JSON_대신_오류_페이지가_오면_다시_시도한다() {
		KricClient client = client("key", 3);
		server.expect(times(2), method(HttpMethod.GET)).andRespond(withSuccess(GIF_PAGE, MediaType.IMAGE_GIF));
		server.expect(method(HttpMethod.GET)).andRespond(withSuccess("""
			{"header":{"resultCnt":1,"resultCode":"00","resultMsg":"정상 처리되었습니다."},
			 "body":[{"railOprIsttCd":"S1","trnNo":"2004","stinCd":"201","lnCd":"2","arvTm":"053900","dptTm":"053930"}]}""",
			MediaType.APPLICATION_JSON));

		assertThat(client.timetable(CITY_HALL, KricDayType.WEEKDAY)).hasSize(1);
		server.verify();
	}

	@Test
	void 끝까지_실패하면_서비스_키_없이_실패_이유를_알린다() {
		KricClient client = client("secret-key", 2);
		server.expect(method(HttpMethod.GET)).andRespond(withSuccess(GIF_PAGE, MediaType.IMAGE_GIF));
		server.expect(method(HttpMethod.GET)).andRespond(withServerError());

		assertThatThrownBy(() -> client.routeStations("2"))
			.isInstanceOf(KricApiException.class)
			.hasMessageContaining("subwayRouteInfo")
			.hasMessageNotContaining("secret-key");
	}

	@Test
	void 오류_코드가_오면_바로_실패한다() {
		KricClient client = client("key", 3);
		server.expect(method(HttpMethod.GET)).andRespond(withSuccess("""
			{"header":{"resultCnt":0,"resultCode":"99","resultMsg":"인증키가 올바르지 않습니다."}}""",
			MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.routeStations("2"))
			.isInstanceOf(KricApiException.class)
			.hasMessageContaining("99")
			.hasMessageContaining("인증키가 올바르지 않습니다.");
		server.verify();
	}

	@Test
	void 서비스_키가_없으면_부르지_않는다() {
		KricClient client = client(" ", 1);

		assertThat(client.hasServiceKey()).isFalse();
		assertThatThrownBy(() -> client.routeStations("2"))
			.isInstanceOf(KricApiException.class)
			.hasMessageContaining("KRIC_API_KEY");
	}
}
