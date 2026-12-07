package com.hoesikday.backend.address.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * 행안부 좌표제공 API 응답 원문 (resultType=json). 숫자도 모두 문자열로 온다.
 * <pre>
 * {"results":{"common":{"errorCode":"0","errorMessage":"정상","totalCount":"1"},
 *  "juso":[{"entX":"959031.8590521666","entY":"1944629.8898794334","bdNm":"강남파이낸스센터", ...}]}}
 * </pre>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record JusoCoordApiResponse(Results results) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Results(Common common, List<Coord> juso) {
	}

	/** errorCode "0"이 정상. 오류도 HTTP 200으로 오고 이 값으로만 알 수 있다 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Common(String errorCode, String errorMessage, String totalCount) {
	}

	/**
	 * @param entX 출입구 X 좌표 (UTM-K, EPSG:5179, 미터)
	 * @param entY 출입구 Y 좌표 (UTM-K, EPSG:5179, 미터)
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Coord(String entX, String entY) {
	}
}
