package com.hoesikday.backend.route.client;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.config.KakaoMapProperties;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 카카오모빌리티 미래 운행 정보 길찾기로 택시 요금 조회 (무료 하루 5,000건).
 * 회식이 끝난 밤의 요금이 필요해, 출발 시각을 지정할 수 있는 API 사용. 받은 요금에 심야 할증은 미포함.
 * 키 문제·한도 초과·장애·길 없음은 모두 503 ROUTE_503, 호출하는 쪽에서 추정 요금으로 대체
 */
@Slf4j
@Component
public class KakaoTaxiFareClient {

	static final String PATH = "/v1/future/directions";

	/** 한국 시각 */
	private static final DateTimeFormatter DEPARTURE = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

	private static final int MAX_LOGGED_BODY = 200;

	private final RestClient restClient;
	private final KakaoMapProperties properties;

	public KakaoTaxiFareClient(RestClient kakaoMobilityRestClient, KakaoMapProperties properties) {
		this.restClient = kakaoMobilityRestClient;
		this.properties = properties;
	}

	/** departure는 현재보다 뒤의 한국 시각만 가능, 반환값은 심야 할증을 뺀 요금 (원) */
	public int taxiFare(LatLng from, LatLng to, LocalDateTime departure) {
		if (properties.restApiKey() == null || properties.restApiKey().isBlank()) {
			log.error("카카오 REST API 키가 없습니다. .env의 KAKAO_REST_API_KEY를 확인하세요.");
			throw unavailable();
		}

		KakaoFutureDirectionsResponse response;
		try {
			response = restClient.get()
				.uri(uri -> uri.path(PATH)
					// 카카오모빌리티 좌표는 "경도,위도" 순서
					.queryParam("origin", from.longitude() + "," + from.latitude())
					.queryParam("destination", to.longitude() + "," + to.latitude())
					.queryParam("departure_time", DEPARTURE.format(departure))
					.queryParam("summary", true)
					.build())
				.header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.restApiKey())
				.retrieve()
				.body(KakaoFutureDirectionsResponse.class);
		} catch (RestClientResponseException e) {
			// 401 키 문제, 400 출발 시각이 지났음·한도 초과 등. 응답 본문에 키가 없어 앞부분만 기록
			log.warn("카카오모빌리티 길찾기 API 오류 응답: {} {}", e.getStatusCode().value(),
				abbreviate(e.getResponseBodyAsString()));
			throw unavailable();
		} catch (RestClientException e) {
			// 예외 메시지·스택에 요청 정보가 들어갈 수 있어 종류만 기록
			log.warn("카카오모빌리티 길찾기 API 호출 실패: {} (원인: {})", e.getClass().getSimpleName(), rootCauseName(e));
			throw unavailable();
		}

		if (response == null || response.routes() == null || response.routes().isEmpty()) {
			log.warn("카카오모빌리티 길찾기 API 응답 형식이 예상과 다릅니다.");
			throw unavailable();
		}
		KakaoFutureDirectionsResponse.Route route = response.routes().getFirst();
		if (route.resultCode() == null || route.resultCode() != 0) {
			// 출발지·도착지가 5m 안이거나 길이 없으면, 추정 요금으로 대체하므로 로그만 기록
			log.info("카카오모빌리티 길찾기 결과 없음: {} {}", route.resultCode(), route.resultMessage());
			throw unavailable();
		}
		if (route.summary() == null || route.summary().fare() == null || route.summary().fare().taxi() == null) {
			log.warn("카카오모빌리티 길찾기 API 응답에 택시 요금이 없습니다.");
			throw unavailable();
		}
		return route.summary().fare().taxi();
	}

	private static RouteException unavailable() {
		return new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
	}

	private static String abbreviate(String body) {
		if (body == null) {
			return "";
		}
		return body.length() <= MAX_LOGGED_BODY ? body : body.substring(0, MAX_LOGGED_BODY) + "...";
	}

	private static String rootCauseName(Throwable e) {
		Throwable cause = e;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause.getClass().getSimpleName();
	}
}
