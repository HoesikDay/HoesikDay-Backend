package com.hoesikday.backend.holiday.client;

import com.hoesikday.backend.holiday.config.HolidayApiProperties;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * 한국천문연구원 특일정보 API의 공휴일 정보 조회(getRestDeInfo).
 * <p>
 * 응답 JSON은 모양이 일정하지 않아 정해진 클래스 대신 JsonNode로 읽는다.
 * <ul>
 *   <li>공휴일이 여러 개면 {@code items.item}이 배열, 하나면 객체, 없으면 {@code items}가 빈 문자열</li>
 *   <li>인증키 오류 등은 {@code response} 대신 {@code OpenAPI_ServiceResponse}로 온다</li>
 * </ul>
 * 인증키는 URL 쿼리로만 받는 API라 URL에 들어간다. 실패를 기록할 때 URL이 담길 수 있는 예외 메시지는 남기지 않는다.
 */
@Slf4j
@Component
public class SpecialDayClient {

	static final String PATH = "/B090041/openapi/service/SpcdeInfoService/getRestDeInfo";

	private static final String OK = "00";
	/** 한 달 공휴일은 많아야 몇 개라 한 페이지로 충분하다 */
	private static final int ROWS = 50;
	private static final DateTimeFormatter LOCDATE = DateTimeFormatter.BASIC_ISO_DATE;

	private final RestClient restClient;
	private final HolidayApiProperties properties;

	public SpecialDayClient(RestClient holidayRestClient, HolidayApiProperties properties) {
		this.restClient = holidayRestClient;
		this.properties = properties;
	}

	/** 인증키가 있는지. 없으면 갱신을 건너뛴다 */
	public boolean hasServiceKey() {
		return properties.serviceKey() != null && !properties.serviceKey().isBlank();
	}

	/**
	 * 그 달의 공휴일 (쉬는 날만, isHoliday = Y). 같은 날짜가 두 번 나올 수 있다 (공휴일이 겹치는 날).
	 *
	 * @throws SpecialDayApiException 인증키 없음, 연결 실패, 오류 응답, 응답 형식이 다름
	 */
	public List<SpecialDay> getHolidays(int year, int month) {
		if (!hasServiceKey()) {
			throw new SpecialDayApiException("특일정보 API 인증키가 없습니다. .env의 DATA_GO_KR_SERVICE_KEY를 확인하세요.");
		}
		JsonNode root;
		try {
			root = restClient.get()
				.uri(uri -> uri.path(PATH)
					.queryParam("serviceKey", "{serviceKey}")
					.queryParam("solYear", year)
					.queryParam("solMonth", "%02d".formatted(month))
					.queryParam("numOfRows", ROWS)
					.queryParam("_type", "json")
					.build(decodedServiceKey()))
				.retrieve()
				.body(JsonNode.class);
		} catch (RestClientException e) {
			// 예외 메시지에는 인증키가 든 URL이 들어갈 수 있어 종류만 남긴다
			throw new SpecialDayApiException("특일정보 API 호출 실패: " + e.getClass().getSimpleName()
				+ " (원인: " + rootCauseName(e) + ")");
		}
		return parse(root, year, month);
	}

	/**
	 * Encoding 키(이미 %XX로 인코딩됨)를 넣었으면 원래 키로 되돌린다. 보낼 때 RestClient가 다시 한 번만 인코딩한다.
	 * Encoding 키를 그대로 보내면 % 가 %25로 두 번 인코딩되어 키가 틀린다.
	 */
	private String decodedServiceKey() {
		String key = properties.serviceKey().strip();
		return key.contains("%") ? URLDecoder.decode(key, StandardCharsets.UTF_8) : key;
	}

	private static List<SpecialDay> parse(JsonNode root, int year, int month) {
		if (root == null) {
			throw new SpecialDayApiException("특일정보 API 응답이 비어 있습니다.");
		}
		JsonNode errorHeader = root.path("OpenAPI_ServiceResponse").path("cmmMsgHeader");
		if (!errorHeader.isMissingNode()) {
			throw new SpecialDayApiException("특일정보 API 오류: " + errorHeader.path("returnAuthMsg").asString("")
				+ " / " + errorHeader.path("errMsg").asString(""));
		}
		JsonNode response = root.path("response");
		String resultCode = response.path("header").path("resultCode").asString("");
		if (!OK.equals(resultCode)) {
			throw new SpecialDayApiException("특일정보 API 오류: " + resultCode + " "
				+ response.path("header").path("resultMsg").asString(""));
		}
		JsonNode items = response.path("body").path("items");
		if (!items.isObject()) {
			// 그 달에 공휴일이 없으면 items가 빈 문자열("")로 온다
			return List.of();
		}
		JsonNode item = items.path("item");
		List<JsonNode> nodes = new ArrayList<>();
		if (item.isArray()) {
			item.forEach(nodes::add);
		} else if (item.isObject()) {
			nodes.add(item);
		}

		List<SpecialDay> holidays = new ArrayList<>();
		for (JsonNode node : nodes) {
			if (!"Y".equals(node.path("isHoliday").asString(""))) {
				continue;
			}
			LocalDate date = parseDate(node.path("locdate").asString(""), year, month);
			String name = node.path("dateName").asString("").strip();
			holidays.add(new SpecialDay(date, name.isEmpty() ? "공휴일" : name));
		}
		return holidays;
	}

	/** locdate는 20261225 같은 숫자다. 요청한 달이 아니면 응답이 잘못된 것이다 */
	private static LocalDate parseDate(String locdate, int year, int month) {
		try {
			LocalDate date = LocalDate.parse(locdate, LOCDATE);
			if (date.getYear() != year || date.getMonthValue() != month) {
				throw new SpecialDayApiException("특일정보 API가 요청한 달이 아닌 날짜를 보냈습니다: " + locdate);
			}
			return date;
		} catch (DateTimeParseException e) {
			throw new SpecialDayApiException("특일정보 API 날짜 형식이 다릅니다: " + locdate);
		}
	}

	private static String rootCauseName(Throwable e) {
		Throwable cause = e;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause.getClass().getSimpleName();
	}
}
