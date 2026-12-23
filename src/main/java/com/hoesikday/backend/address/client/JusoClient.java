package com.hoesikday.backend.address.client;

import com.hoesikday.backend.address.client.JusoSearchApiResponse.Common;
import com.hoesikday.backend.address.client.JusoSearchApiResponse.Juso;
import com.hoesikday.backend.address.config.JusoProperties;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 행정안전부 도로명주소 검색 API 호출.
 * 승인키는 POST 본문으로 전송 (URL에 넣으면 연결 오류 때 로그에 키가 남음).
 * 오류도 HTTP 200으로 오므로 본문의 errorCode로 구분, 검색어 문제는 오류 대신 안내 문구 반환
 */
@Slf4j
@Component
public class JusoClient {

	static final String SEARCH_PATH = "/addrlink/addrLinkApi.do";

	private static final String OK = "0";

	/** 승인키 문제: E0001 승인되지 않은 키, E0014 개발 승인키 기간 만료 */
	private static final Set<String> KEY_ERRORS = Set.of("E0001", "E0014");

	/** 검색어 문제 오류 코드의 접두사 (승인키 문제 제외). 시스템 오류는 -999 등 */
	private static final String INPUT_ERROR_PREFIX = "E";

	private final RestClient restClient;
	private final JusoProperties properties;

	public JusoClient(RestClient jusoRestClient, JusoProperties properties) {
		this.restClient = jusoRestClient;
		this.properties = properties;
	}

	public JusoSearchResult search(String keyword, int page, int size) {
		if (properties.searchKey() == null || properties.searchKey().isBlank()) {
			log.error("주소 검색 API 승인키가 없습니다. .env의 JUSO_SEARCH_API_KEY를 확인하세요.");
			throw new AddressException(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE);
		}

		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("confmKey", properties.searchKey());
		form.add("keyword", keyword);
		form.add("currentPage", String.valueOf(page));
		form.add("countPerPage", String.valueOf(size));
		form.add("resultType", "json");

		JusoSearchApiResponse response;
		try {
			response = restClient.post()
				.uri(SEARCH_PATH)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(JusoSearchApiResponse.class);
		} catch (RestClientException e) {
			// 예외 메시지·스택에 요청 정보가 들어갈 수 있어 종류만 기록
			log.warn("주소 검색 API 호출 실패: {} (원인: {})", e.getClass().getSimpleName(), rootCauseName(e));
			throw new AddressException(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE);
		}

		if (response == null || response.results() == null || response.results().common() == null) {
			log.warn("주소 검색 API 응답 형식이 예상과 다릅니다.");
			throw new AddressException(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE);
		}
		return toResult(response.results());
	}

	private static JusoSearchResult toResult(JusoSearchApiResponse.Results results) {
		Common common = results.common();
		String errorCode = common.errorCode();
		if (!OK.equals(errorCode)) {
			if (KEY_ERRORS.contains(errorCode)) {
				log.error("주소 검색 API 승인키 문제: {} {}", errorCode, common.errorMessage());
				throw new AddressException(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE);
			}
			if (errorCode != null && errorCode.startsWith(INPUT_ERROR_PREFIX)) {
				return JusoSearchResult.guide(common.errorMessage());
			}
			log.warn("주소 검색 API 오류: {} {}", errorCode, common.errorMessage());
			throw new AddressException(AddressErrorCode.ADDRESS_SEARCH_UNAVAILABLE);
		}

		List<JusoAddress> addresses = results.juso() == null ? List.of()
			: results.juso().stream().map(JusoClient::toAddress).toList();
		return new JusoSearchResult(parseInt(common.totalCount()), addresses, null);
	}

	private static JusoAddress toAddress(Juso juso) {
		return new JusoAddress(
			juso.roadAddrPart1(),
			juso.jibunAddr(),
			juso.emdNm(),
			blankToNull(juso.bdNm()),
			juso.zipNo(),
			new BuildingKey(juso.admCd(), juso.rnMgtSn(), juso.udrtYn(), juso.buldMnnm(), juso.buldSlno()));
	}

	private static int parseInt(String value) {
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static String rootCauseName(Throwable e) {
		Throwable cause = e;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause.getClass().getSimpleName();
	}
}
