package com.hoesikday.backend.address.client;

import java.util.List;

/** guide: 검색어를 고쳐야 할 때 행안부가 주는 안내 문구, 정상이면 null */
public record JusoSearchResult(int totalCount, List<JusoAddress> addresses, String guide) {

	public static JusoSearchResult guide(String message) {
		return new JusoSearchResult(0, List.of(), message);
	}
}
