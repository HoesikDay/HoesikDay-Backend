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
 * KRIC 도시철도 전체노선정보, 열차별 운행시각표 API 호출 (수동 적재 전용).
 * 빠르게 연달아 호출하면 200 응답에 JSON 대신 GIF 오류 페이지가 와서 간격을 두고 재시도.
 * 서비스 키를 URL로만 받는 API라, 실패 로그에 URL이 담길 수 있는 예외 메시지는 제외
 */
@Slf4j
@Component
public class KricClient {

	static final String ROUTE_PATH = "/openapi/trainUseInfo/subwayRouteInfo";
	static final String TIMETABLE_PATH = "/openapi/trainUseInfo/subwayTimetable";

	/** 수도권 */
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

	public boolean hasServiceKey() {
		return properties.serviceKey() != null && !properties.serviceKey().isBlank();
	}

	/** 수도권 노선 하나의 역 목록 (노선 코드를 빼면 데이터 없음으로 응답) */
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

	/** 한 역의 하루치 시각표, 운행이 없는 요일이면 빈 목록 */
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
			// 매 호출 전에 대기, 재시도는 더 길게 대기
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
				// 예외 메시지에 서비스 키가 든 URL이 들어갈 수 있어 종류만 기록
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

	/** 빈 값은 null로 통일 (시각표의 출발역 도착 시각 등) */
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
