package com.hoesikday.backend.address.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** 행안부 도로명주소 검색 API 응답 원문, 숫자도 모두 문자열 */
@JsonIgnoreProperties(ignoreUnknown = true)
record JusoSearchApiResponse(Results results) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Results(Common common, List<Juso> juso) {
	}

	/** errorCode "0"이 정상. 오류도 HTTP 200이라 이 값으로만 구분 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Common(String errorCode, String errorMessage, String totalCount, String currentPage) {
	}

	/**
	 * roadAddrPart1: 참고항목을 뺀 도로명 주소, emdNm: 읍면동, bdNm: 건물명 (없으면 빈 문자열).
	 * admCd부터 buldSlno까지는 좌표제공 API에 보내는 건물 식별값
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Juso(String roadAddrPart1, String jibunAddr, String emdNm, String bdNm, String zipNo,
		String admCd, String rnMgtSn, String udrtYn, String buldMnnm, String buldSlno) {
	}
}
