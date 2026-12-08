package com.hoesikday.backend.transit.kric;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 국가철도공단 철도산업정보센터(KRIC) Open API: 도시철도 전체노선정보, 열차별 운행시각표.
 * <ul>
 *   <li>정상이면 {@code header.resultCode}가 00이고 {@code body}가 배열이다. 데이터가 없으면 03이다</li>
 *   <li>빠르게 연달아 부르면 200 응답에 JSON 대신 GIF 오류 페이지가 온다. 간격을 두고 다시 시도한다</li>
 * </ul>
 * 서비스 키는 URL 쿼리로만 받는 API라 URL에 들어간다. 실패를 기록할 때 URL이 담길 수 있는 예외 메시지는 남기지 않는다.
 * 사용자 요청이 아니라 수동 적재에서만 부른다.
 */
@Slf4j
@Component
public class KricClient {

	static final String ROUTE_PATH = "/openapi/trainUseInfo/subwayRouteInfo";
	static final String TIMETABLE_PATH = "/openapi/trainUseInfo/subwayTimetable";

	/** 수도권 (mreaWideCd) */
	private static final String CAPITAL_AREA = "01";
	private static final String OK = "00";
	private static final String NO_DATA = "03";

	private final RestClient restClient;
	private final KricApiProperties properties;
	private final JsonMapper jsonMapper;

	public KricClient(RestClient kricRestClient, KricApiProperties properties, JsonMapper jsonMapper) {
		this.restClient = kricRestClient;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	/** 서비스 키가 있는지 */
	public boolean hasServiceKey() {
		return properties.serviceKey() != null && !properties.serviceKey().isBlank();
	}

	/**
	 * 수도권 노선 하나의 역 목록 (노선 코드는 필수다. 빼면 데이터가 없다고 온다).
	 *
	 * @throws KricApiException 서비스 키 없음, 연결 실패, 오류 응답, 형식 다름
	 */
	public List<KricRouteStation> routeStations(String lineCode) {
		Map<String, String> params = new LinkedHashMap<>();
		params.put("mreaWideCd", CAPITAL_AREA);
		params.put("lnCd", lineCode);
		List<KricRouteStation> stations = new ArrayList<>();
		for (JsonNode row : call(ROUTE_PATH, params)) {
			stations.add(new KricRouteStation(
				text(row, "railOprIsttCd"),
				text(row, "lnCd"),
				text(row, "stinCd"),
				text(row, "stinNm"),
				row.path("stinConsOrdr").asInt()
			));
		}
		return stations;
	}

	/**
	 * 한 역(운영기관·노선·역 코드)의 하루치 시각표. 운행이 없는 요일이면 빈 목록이다.
	 *
	 * @throws KricApiException 서비스 키 없음, 연결 실패, 오류 응답, 형식 다름
	 */
	public List<KricStop> timetable(KricRouteStation station, KricDayType dayType) {
		Map<String, String> params = new LinkedHashMap<>();
		params.put("railOprIsttCd", station.operatorCode());
		params.put("lnCd", station.lineCode());
		params.put("stinCd", station.stationCode());
		params.put("dayCd", dayType.getCode());
		List<KricStop> stops = new ArrayList<>();
		for (JsonNode row : call(TIMETABLE_PATH, params)) {
			stops.add(new KricStop(text(row, "trnNo"), text(row, "arvTm"), text(row, "dptTm")));
		}
		return stops;
	}

	private List<JsonNode> call(String path, Map<String, String> params) {
		if (!hasServiceKey()) {
			throw new KricApiException("KRIC API 서비스 키가 없습니다. .env의 KRIC_API_KEY를 확인하세요.");
		}
		String lastFailure = "";
		for (int attempt = 1; attempt <= properties.maxAttempts(); attempt++) {
			// 매 호출 전에 쉬고, 다시 시도할 때는 더 오래 쉰다
			pause(properties.requestInterval().multipliedBy(attempt == 1 ? 1 : attempt * 3L));
			String body;
			try {
				body = restClient.get()
					.uri(uri -> {
						uri.path(path)
							.queryParam("serviceKey", "{serviceKey}")
							.queryParam("format", "json");
						params.forEach(uri::queryParam);
						return uri.build(properties.serviceKey().strip());
					})
					.retrieve()
					.body(String.class);
			} catch (RestClientException e) {
				// 예외 메시지에는 서비스 키가 든 URL이 들어갈 수 있어 종류만 남긴다
				lastFailure = e.getClass().getSimpleName();
				log.debug("KRIC API 호출 실패 ({}회째): {} {}", attempt, path, params);
				continue;
			}
			JsonNode root = parse(body);
			if (root == null) {
				lastFailure = "JSON이 아닌 응답 (호출이 너무 잦을 때 오는 오류 페이지)";
				log.debug("KRIC API가 JSON이 아닌 응답을 보냈습니다 ({}회째): {} {}", attempt, path, params);
				continue;
			}
			return rows(root, path, params);
		}
		throw new KricApiException("KRIC API 호출 실패 " + path + " " + params + ": " + lastFailure);
	}

	/** JSON이 아니면 null (GIF 오류 페이지 등) */
	private JsonNode parse(String body) {
		if (body == null || !body.stripLeading().startsWith("{")) {
			return null;
		}
		try {
			return jsonMapper.readTree(body);
		} catch (JacksonException e) {
			return null;
		}
	}

	private static List<JsonNode> rows(JsonNode root, String path, Map<String, String> params) {
		JsonNode header = root.path("header");
		String resultCode = header.path("resultCode").asString("");
		if (NO_DATA.equals(resultCode)) {
			return List.of();
		}
		if (!OK.equals(resultCode)) {
			throw new KricApiException("KRIC API 오류 " + path + " " + params + ": " + resultCode + " "
				+ header.path("resultMsg").asString(""));
		}
		JsonNode body = root.path("body");
		if (!body.isArray()) {
			throw new KricApiException("KRIC API 응답 형식이 다릅니다 (body가 배열이 아님): " + path + " " + params);
		}
		List<JsonNode> rows = new ArrayList<>();
		body.forEach(rows::add);
		return rows;
	}

	/** 빈 값은 null로 통일한다 (시각표의 출발역 도착 시각 등) */
	private static String text(JsonNode row, String field) {
		JsonNode value = row.path(field);
		if (value.isNull() || value.isMissingNode()) {
			return null;
		}
		String text = value.asString("").strip();
		return text.isEmpty() ? null : text;
	}

	private static void pause(Duration duration) {
		if (duration.isZero() || duration.isNegative()) {
			return;
		}
		try {
			Thread.sleep(duration);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new KricApiException("KRIC API 호출을 기다리다 중단되었습니다.");
		}
	}
}
