package com.hoesikday.backend.address.client;

import com.hoesikday.backend.address.config.JusoProperties;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 행안부 좌표제공 API 호출: 주소 검색 결과의 건물 식별값({@link BuildingKey})으로 건물 출입구 좌표를 받는다.
 * <p>
 * 주소 검색({@link JusoClient})과 승인키·응답이 달라 클래스를 나눴다. 승인키 취급은 같다:
 * URL이 아니라 POST 본문으로 보내고, 실패를 기록할 때 예외 메시지를 그대로 남기지 않는다.
 * <ul>
 *   <li>좌표가 없음(결과 0건, 식별값 문제): 빈 값. 사용자에게 주소를 다시 고르라고 안내한다 (400)</li>
 *   <li>승인키 문제, 시스템 오류, 연결 실패, 응답 형식 다름: 503 ADDRESS_503_2. 원인은 서버 로그에 남긴다</li>
 * </ul>
 */
@Slf4j
@Component
public class JusoCoordClient {

	static final String COORD_PATH = "/addrlink/addrCoordApi.do";

	private static final String OK = "0";

	/** 승인키 문제: E0001 승인되지 않은 키, E0014 개발 승인키 기간 만료 */
	private static final Set<String> KEY_ERRORS = Set.of("E0001", "E0014");

	/** 입력값 문제 오류 코드는 E로 시작한다 (승인키 문제 제외). 시스템 오류는 -999 등 */
	private static final String INPUT_ERROR_PREFIX = "E";

	private final RestClient restClient;
	private final JusoProperties properties;

	public JusoCoordClient(RestClient jusoRestClient, JusoProperties properties) {
		this.restClient = jusoRestClient;
		this.properties = properties;
	}

	/**
	 * @return 건물 출입구 좌표 (UTM-K). 행안부에 좌표가 없으면 빈 값
	 * @throws AddressException 승인키 문제, 행안부 장애, 시간 초과 (503)
	 */
	public Optional<UtmkPoint> find(BuildingKey key) {
		if (properties.coordKey() == null || properties.coordKey().isBlank()) {
			log.error("좌표제공 API 승인키가 없습니다. .env의 JUSO_COORD_API_KEY를 확인하세요.");
			throw unavailable();
		}

		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("confmKey", properties.coordKey());
		form.add("admCd", key.admCd());
		form.add("rnMgtSn", key.rnMgtSn());
		form.add("udrtYn", key.udrtYn());
		form.add("buldMnnm", key.buldMnnm());
		form.add("buldSlno", key.buldSlno());
		form.add("resultType", "json");

		JusoCoordApiResponse response;
		try {
			response = restClient.post()
				.uri(COORD_PATH)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(JusoCoordApiResponse.class);
		} catch (RestClientException e) {
			// 예외 메시지·스택에는 요청 정보가 들어갈 수 있어 종류만 남긴다
			log.warn("좌표제공 API 호출 실패: {} (원인: {})", e.getClass().getSimpleName(), rootCauseName(e));
			throw unavailable();
		}

		if (response == null || response.results() == null || response.results().common() == null) {
			log.warn("좌표제공 API 응답 형식이 예상과 다릅니다.");
			throw unavailable();
		}
		return toPoint(response.results(), key);
	}

	private static Optional<UtmkPoint> toPoint(JusoCoordApiResponse.Results results, BuildingKey key) {
		JusoCoordApiResponse.Common common = results.common();
		String errorCode = common.errorCode();
		if (!OK.equals(errorCode)) {
			if (KEY_ERRORS.contains(errorCode)) {
				log.error("좌표제공 API 승인키 문제: {} {}", errorCode, common.errorMessage());
				throw unavailable();
			}
			if (errorCode != null && errorCode.startsWith(INPUT_ERROR_PREFIX)) {
				log.info("좌표제공 API가 식별값 {}를 받지 않았습니다: {} {}", key.value(), errorCode, common.errorMessage());
				return Optional.empty();
			}
			log.warn("좌표제공 API 오류: {} {}", errorCode, common.errorMessage());
			throw unavailable();
		}
		if (results.juso() == null || results.juso().isEmpty()) {
			return Optional.empty();
		}

		JusoCoordApiResponse.Coord coord = results.juso().getFirst();
		try {
			return Optional.of(new UtmkPoint(Double.parseDouble(coord.entX()), Double.parseDouble(coord.entY())));
		} catch (NullPointerException | NumberFormatException e) {
			// 좌표 칸이 비어 있는 건물(공사 중 등)이 있다
			log.info("좌표제공 API가 식별값 {}의 좌표를 비워서 보냈습니다.", key.value());
			return Optional.empty();
		}
	}

	private static AddressException unavailable() {
		return new AddressException(AddressErrorCode.ADDRESS_LOCATION_UNAVAILABLE);
	}

	private static String rootCauseName(Throwable e) {
		Throwable cause = e;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause.getClass().getSimpleName();
	}
}
