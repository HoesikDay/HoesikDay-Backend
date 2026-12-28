package com.hoesikday.backend.address.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** 행안부 좌표제공 API 응답 원문, 숫자도 모두 문자열 */
@JsonIgnoreProperties(ignoreUnknown = true)
record JusoCoordApiResponse(Results results) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Results(Common common, List<Coord> juso) {
	}

	/** errorCode "0"이 정상. 오류도 HTTP 200이라 이 값으로만 구분 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Common(String errorCode, String errorMessage, String totalCount) {
	}

	/** 건물 출입구 좌표 (UTM-K, 미터) */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Coord(String entX, String entY) {
	}
}
