package com.hoesikday.backend.address.service;

import com.hoesikday.backend.address.client.JusoClient;
import com.hoesikday.backend.address.client.JusoSearchResult;
import com.hoesikday.backend.address.dto.AddressResponse;
import com.hoesikday.backend.address.dto.AddressSearchResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AddressService {

	/** 한 페이지 결과 수 */
	static final int PAGE_SIZE = 10;

	/** 이보다 짧은 검색어는 행안부를 부르지 않는다 (행안부도 두 글자 이상만 검색한다) */
	static final int MIN_QUERY_LENGTH = 2;

	private final JusoClient jusoClient;

	/**
	 * 주소 검색. 입력할 때마다 부르는 화면을 고려해, 검색어가 짧으면 행안부를 부르지 않고 빈 결과를 돌려준다
	 * (호출 한도 절약).
	 */
	public AddressSearchResponse search(String query, int page) {
		String keyword = query == null ? "" : query.strip();
		if (keyword.length() < MIN_QUERY_LENGTH) {
			return AddressSearchResponse.empty(page);
		}

		JusoSearchResult result = jusoClient.search(keyword, page, PAGE_SIZE);
		boolean hasNext = (long) page * PAGE_SIZE < result.totalCount();
		return new AddressSearchResponse(
			result.totalCount(),
			page,
			hasNext,
			result.addresses().stream().map(AddressResponse::of).toList(),
			result.guide());
	}
}
