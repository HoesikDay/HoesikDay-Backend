package com.hoesikday.backend.address.service;

import com.hoesikday.backend.address.client.JusoClient;
import com.hoesikday.backend.address.client.JusoSearchResult;
import com.hoesikday.backend.address.dto.AddressResponse;
import com.hoesikday.backend.address.dto.AddressSearchResponse;
import com.hoesikday.backend.address.dto.NearestStationResponse;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.service.StationService;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AddressService {

	static final int PAGE_SIZE = 10;

	/** 행안부의 최소 검색어 길이 */
	static final int MIN_QUERY_LENGTH = 2;

	private final JusoClient jusoClient;
	private final AddressLocator addressLocator;
	private final StationService stationService;

	/** 입력할 때마다 호출되므로, 짧은 검색어는 행안부 호출 없이 빈 결과 반환 (호출 한도 절약) */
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

	/** 저장하지 않는 미리보기. 기준은 내 정보의 homeNearestStation과 동일 */
	public NearestStationResponse nearestStation(String addressKey) {
		Point location = addressLocator.locate(addressKey);
		StationSearchResponse station = stationService.findNearest(location)
			.map(nearest -> StationSearchResponse.of(stationService.groupOf(nearest)))
			.orElse(null);
		return new NearestStationResponse(station);
	}
}
