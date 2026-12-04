package com.hoesikday.backend.address.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * 행안부 도로명주소 검색 API 응답 원문 (resultType=json). 숫자도 모두 문자열로 온다.
 * 우리가 쓰는 항목만 받고 나머지(영문 주소 등)는 무시한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record JusoSearchApiResponse(Results results) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Results(Common common, List<Juso> juso) {
	}

	/** errorCode "0"이 정상. 오류도 HTTP 200으로 오고 이 값으로만 알 수 있다 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Common(String errorCode, String errorMessage, String totalCount, String currentPage) {
	}

	/**
	 * @param roadAddrPart1 도로명 주소 (참고항목 제외). 예) 서울특별시 강남구 테헤란로 152
	 * @param jibunAddr     지번 주소
	 * @param emdNm         읍면동. 예) 역삼동
	 * @param bdNm          건물명 (없으면 빈 문자열)
	 * @param zipNo         우편번호
	 * @param admCd         행정구역코드 ─┐
	 * @param rnMgtSn       도로명코드    │ 좌표제공 API를 부를 때 쓰는 건물 식별값
	 * @param udrtYn        지하여부      │
	 * @param buldMnnm      건물본번      │
	 * @param buldSlno      건물부번     ─┘
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Juso(String roadAddrPart1, String jibunAddr, String emdNm, String bdNm, String zipNo,
		String admCd, String rnMgtSn, String udrtYn, String buldMnnm, String buldSlno) {
	}
}
