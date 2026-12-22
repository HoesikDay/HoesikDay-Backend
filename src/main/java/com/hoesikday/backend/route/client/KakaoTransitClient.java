package com.hoesikday.backend.route.client;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.config.KakaoMapProperties;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 카카오맵 대중교통 경로 조회 호출 ({@code GET /v2/routing/publictraffic}). 무료 하루 1,000건, 넘으면 건당 10원.
 * <p>
 * REST API 키는 URL이 아니라 {@code Authorization: KakaoAK <키>} 헤더로 보내고, 실패를 기록할 때 예외 메시지를 그대로 남기지 않는다.
 * 출발 시각은 지정할 수 없어 부르는 시점 기준 경로가 온다.
 * <ul>
 *   <li>경로 없음(결과 없음, 출발지·도착지가 같음, 근처에 정거장 없음): 빈 목록</li>
 *   <li>키 없음·키 문제·한도 초과, 카카오 장애, 시간 초과, 응답 형식 다름: 503 ROUTE_503. 원인은 서버 로그에 남긴다</li>
 * </ul>
 */
@Slf4j
@Component
public class KakaoTransitClient {

	static final String PATH = "/v2/routing/publictraffic";

	private static final String OK = "OK";

	/** 경로가 없다는 뜻의 상태 (요청은 정상): 결과 없음, 출발지·도착지가 같음, 출발지·도착지 근처에 정거장 없음 */
	private static final Set<String> NO_ROUTE = Set.of("NO_RESULTS", "EQUAL_POINTS", "STARTNODES_NULL",
		"ENDNODES_NULL");

	private static final int MAX_LOGGED_BODY = 200;

	private final RestClient restClient;
	private final KakaoMapProperties properties;

	public KakaoTransitClient(RestClient kakaoMapRestClient, KakaoMapProperties properties) {
		this.restClient = kakaoMapRestClient;
		this.properties = properties;
	}

	/**
	 * @return 카카오가 준 경로 (카카오 순서 그대로, 시간순이 아니다). 경로가 없으면 빈 목록
	 * @throws RouteException 키 문제, 한도 초과, 카카오 장애, 시간 초과 (503)
	 */
	public List<KakaoTransitApiResponse.Route> find(LatLng from, LatLng to) {
		if (properties.restApiKey() == null || properties.restApiKey().isBlank()) {
			log.error("카카오 REST API 키가 없습니다. .env의 KAKAO_REST_API_KEY를 확인하세요.");
			throw unavailable();
		}

		KakaoTransitApiResponse response;
		try {
			response = restClient.get()
				.uri(uri -> uri.path(PATH)
					.queryParam("start_x", from.longitude())
					.queryParam("start_y", from.latitude())
					.queryParam("end_x", to.longitude())
					.queryParam("end_y", to.latitude())
					.build())
				.header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.restApiKey())
				.retrieve()
				.body(KakaoTransitApiResponse.class);
		} catch (RestClientResponseException e) {
			// 401 키 문제, 400 한도 초과(code -10) 등. 응답 본문에는 키가 없어 앞부분만 남긴다
			log.warn("카카오 대중교통 API 오류 응답: {} {}", e.getStatusCode().value(), abbreviate(e.getResponseBodyAsString()));
			throw unavailable();
		} catch (RestClientException e) {
			// 예외 메시지·스택에는 요청 정보가 들어갈 수 있어 종류만 남긴다
			log.warn("카카오 대중교통 API 호출 실패: {} (원인: {})", e.getClass().getSimpleName(), rootCauseName(e));
			throw unavailable();
		}

		if (response == null || response.status() == null) {
			log.warn("카카오 대중교통 API 응답 형식이 예상과 다릅니다.");
			throw unavailable();
		}
		if (NO_ROUTE.contains(response.status())) {
			return List.of();
		}
		if (!OK.equals(response.status())) {
			// INVALID_REQUEST 등: 우리가 요청을 잘못 만든 경우라 사용자가 고칠 수 없다
			log.warn("카카오 대중교통 API가 요청을 받지 않았습니다: {}", response.status());
			throw unavailable();
		}
		return response.routes() == null ? List.of() : response.routes();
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
