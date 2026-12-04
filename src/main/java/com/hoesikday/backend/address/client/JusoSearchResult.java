package com.hoesikday.backend.address.client;

import java.util.List;

/**
 * 주소 검색 결과.
 *
 * @param totalCount 전체 결과 수
 * @param addresses  이번 페이지의 주소
 * @param guide      검색어를 고쳐야 할 때 행안부가 주는 안내 (예: "주소를 상세히 입력해 주시기 바랍니다."). 정상이면 null
 */
public record JusoSearchResult(int totalCount, List<JusoAddress> addresses, String guide) {

	public static JusoSearchResult guide(String message) {
		return new JusoSearchResult(0, List.of(), message);
	}
}
