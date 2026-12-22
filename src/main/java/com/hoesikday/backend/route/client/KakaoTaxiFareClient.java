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
 * 카카오모빌리티 미래 운행 정보 길찾기 호출 ({@code GET /v1/future/directions}): 정한 출발 시각에 자동차로 갈 때의 택시 요금.
 * 무료 하루 5,000건.
 * <p>
 * 출발 시각을 지정할 수 있어서 고른 API다: 택시는 회식이 끝난 밤에 타는데, 출발 시각이 "지금"으로 정해진 자동차 길찾기는
 * 화면을 여는 시각(낮·퇴근 시간)의 막힘으로 요금을 낸다. 받은 요금에는 심야 할증이 들어 있지 않다 (같은 길을 낮·밤으로 불러 확인).
 * <p>
 * 키는 카카오맵과 같은 REST API 키를 {@code Authorization: KakaoAK <키>} 헤더로 보낸다.
 * 키 없음·키 문제·한도 초과·장애·시간 초과·길 없음(출발지와 도착지가 너무 가까움 등)은 모두 503 ROUTE_503으로 던진다.
 * 부르는 쪽은 이때 우리 추정 요금을 쓴다.
 */
@Slf4j
@Component
public class KakaoTaxiFareClient {

	static final String PATH = "/v1/future/directions";

	/** departure_time 형식. 한국 시각이다 */
	private static final DateTimeFormatter DEPARTURE = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

	private static final int MAX_LOGGED_BODY = 200;

	private final RestClient restClient;
	private final KakaoMapProperties properties;

	public KakaoTaxiFareClient(RestClient kakaoMobilityRestClient, KakaoMapProperties properties) {
		this.restClient = kakaoMobilityRestClient;
		this.properties = properties;
	}

	/**
	 * @param departure 출발 시각 (한국 시각). 지금보다 뒤여야 한다
	 * @return 택시 요금 (원, 심야 할증 없음)
	 * @throws RouteException 키 문제, 한도 초과, 카카오 장애, 시간 초과, 길 없음 (503)
	 */
	public int taxiFare(LatLng from, LatLng to, LocalDateTime departure) {
		if (properties.restApiKey() == null || properties.restApiKey().isBlank()) {
			log.error("카카오 REST API 키가 없습니다. .env의 KAKAO_REST_API_KEY를 확인하세요.");
			throw unavailable();
		}

		KakaoFutureDirectionsResponse response;
		try {
			response = restClient.get()
				.uri(uri -> uri.path(PATH)
					// 카카오모빌리티 좌표는 "경도,위도" 순서다
					.queryParam("origin", from.longitude() + "," + from.latitude())
					.queryParam("destination", to.longitude() + "," + to.latitude())
					.queryParam("departure_time", DEPARTURE.format(departure))
					.queryParam("summary", true)
					.build())
				.header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.restApiKey())
				.retrieve()
				.body(KakaoFutureDirectionsResponse.class);
		} catch (RestClientResponseException e) {
			// 401 키 문제, 400 출발 시각이 지났음·한도 초과 등. 응답 본문에는 키가 없어 앞부분만 남긴다
			log.warn("카카오모빌리티 길찾기 API 오류 응답: {} {}", e.getStatusCode().value(),
				abbreviate(e.getResponseBodyAsString()));
			throw unavailable();
		} catch (RestClientException e) {
			// 예외 메시지·스택에는 요청 정보가 들어갈 수 있어 종류만 남긴다
			log.warn("카카오모빌리티 길찾기 API 호출 실패: {} (원인: {})", e.getClass().getSimpleName(), rootCauseName(e));
			throw unavailable();
		}

		if (response == null || response.routes() == null || response.routes().isEmpty()) {
			log.warn("카카오모빌리티 길찾기 API 응답 형식이 예상과 다릅니다.");
			throw unavailable();
		}
		KakaoFutureDirectionsResponse.Route route = response.routes().getFirst();
		if (route.resultCode() == null || route.resultCode() != 0) {
			// 출발지·도착지가 5m 안, 길 없음 등: 사용자에게는 추정 요금을 보여주면 되는 경우라 로그만 남긴다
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
