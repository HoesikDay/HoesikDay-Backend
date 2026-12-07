package com.hoesikday.backend.holiday.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.hoesikday.backend.holiday.config.HolidayApiProperties;
import com.hoesikday.backend.holiday.config.HolidayClientConfig;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 특일정보 API 응답 해석을 가짜 서버(MockRestServiceServer)로 확인한다. 실제 API는 부르지 않는다 */
class SpecialDayClientTest {

	private static final String BASE_URL = "https://apis.example.test";

	private MockRestServiceServer server;

	private SpecialDayClient client(String serviceKey) {
		HolidayApiProperties properties = new HolidayApiProperties(BASE_URL, serviceKey, Duration.ofSeconds(1),
			Duration.ofSeconds(1));
		RestClient.Builder builder = HolidayClientConfig.builder(properties);
		server = MockRestServiceServer.bindTo(builder).build();
		return new SpecialDayClient(builder.build(), properties);
	}

	private void respond(String json) {
		server.expect(method(HttpMethod.GET)).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
	}

	@Test
	void 공휴일이_여러_개면_배열로_오고_쉬는_날만_고른다() {
		SpecialDayClient client = client("key");
		respond("""
			{"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
			 "body":{"items":{"item":[
			   {"dateKind":"01","dateName":"설날","isHoliday":"Y","locdate":20270206,"seq":1},
			   {"dateKind":"01","dateName":"설날","isHoliday":"Y","locdate":20270207,"seq":1},
			   {"dateKind":"01","dateName":"쉬지 않는 날","isHoliday":"N","locdate":20270210,"seq":1}
			 ]},"numOfRows":50,"pageNo":1,"totalCount":3}}}""");

		assertThat(client.getHolidays(2027, 2)).containsExactly(
			new SpecialDay(LocalDate.of(2027, 2, 6), "설날"),
			new SpecialDay(LocalDate.of(2027, 2, 7), "설날"));
	}

	@Test
	void 공휴일이_하나면_객체로_오고_없으면_빈_문자열로_온다() {
		SpecialDayClient client = client("key");
		respond("""
			{"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
			 "body":{"items":{"item":{"dateKind":"01","dateName":"기독탄신일","isHoliday":"Y","locdate":20261225,"seq":1}},
			 "numOfRows":50,"pageNo":1,"totalCount":1}}}""");
		assertThat(client.getHolidays(2026, 12))
			.containsExactly(new SpecialDay(LocalDate.of(2026, 12, 25), "기독탄신일"));

		client = client("key");
		respond("""
			{"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
			 "body":{"items":"","numOfRows":50,"pageNo":1,"totalCount":0}}}""");
		assertThat(client.getHolidays(2026, 11)).isEmpty();
	}

	@Test
	void 인증키의_특수문자는_한_번만_인코딩하고_Encoding_키도_받는다() {
		// Decoding 키(+ / = 그대로)
		SpecialDayClient client = client("ab+c/d==");
		server.expect(requestTo(allOf(
				containsString("/B090041/openapi/service/SpcdeInfoService/getRestDeInfo"),
				containsString("serviceKey=ab%2Bc%2Fd%3D%3D"),
				containsString("solYear=2026"),
				containsString("solMonth=03"),
				containsString("_type=json"))))
			.andRespond(withSuccess(emptyMonth(), MediaType.APPLICATION_JSON));
		client.getHolidays(2026, 3);
		server.verify();

		// Encoding 키(이미 %XX): 두 번 인코딩(%252B)하지 않는다
		client = client("ab%2Bc%2Fd%3D%3D");
		server.expect(requestTo(containsString("serviceKey=ab%2Bc%2Fd%3D%3D")))
			.andRespond(withSuccess(emptyMonth(), MediaType.APPLICATION_JSON));
		client.getHolidays(2026, 3);
		server.verify();
	}

	@Test
	void 인증키_오류나_결과_코드_오류나_서버_오류는_예외다() {
		SpecialDayClient client = client("key");
		respond("""
			{"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"SERVICE ERROR",
			 "returnAuthMsg":"SERVICE_KEY_IS_NOT_REGISTERED_ERROR","returnReasonCode":"30"}}}""");
		assertThatThrownBy(() -> client.getHolidays(2026, 1))
			.isInstanceOf(SpecialDayApiException.class)
			.hasMessageContaining("SERVICE_KEY_IS_NOT_REGISTERED_ERROR");

		SpecialDayClient second = client("key");
		respond("""
			{"response":{"header":{"resultCode":"22","resultMsg":"LIMITED NUMBER OF SERVICE REQUESTS EXCEEDS ERROR."}}}""");
		assertThatThrownBy(() -> second.getHolidays(2026, 1)).isInstanceOf(SpecialDayApiException.class);

		SpecialDayClient third = client("secret-key");
		server.expect(method(HttpMethod.GET)).andRespond(withServerError());
		assertThatThrownBy(() -> third.getHolidays(2026, 1))
			.isInstanceOf(SpecialDayApiException.class)
			// 실패 메시지에 인증키가 든 URL을 남기지 않는다
			.message().doesNotContain("secret-key");
	}

	@Test
	void 인증키가_없으면_부르지_않는다() {
		SpecialDayClient client = client(" ");

		assertThat(client.hasServiceKey()).isFalse();
		assertThatThrownBy(() -> client.getHolidays(2026, 1)).isInstanceOf(SpecialDayApiException.class);
		server.verify();
	}

	private static String emptyMonth() {
		return """
			{"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
			 "body":{"items":"","numOfRows":50,"pageNo":1,"totalCount":0}}}""";
	}
}
