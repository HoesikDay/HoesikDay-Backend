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

	/** 한 페이지 결과 수 */
	static final int PAGE_SIZE = 10;

	/** 이보다 짧은 검색어는 행안부를 부르지 않는다 (행안부도 두 글자 이상만 검색한다) */
	static final int MIN_QUERY_LENGTH = 2;

	private final JusoClient jusoClient;
	private final AddressLocator addressLocator;
	private final StationService stationService;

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

	/**
	 * 고른 주소의 가장 가까운 역 (저장하지 않는 미리보기). 주소 검색 결과마다 부르지 않고, 고른 주소 하나에만 부른다
	 * (좌표 API를 결과마다 부르면 느리고 호출 한도를 많이 쓴다).
	 * 기준은 내 정보의 homeNearestStation과 같다: 10km 안, 같은 이름·지역의 역은 한 묶음.
	 *
	 * @throws AddressException 식별값 형식 틀림(400 ADDRESS_400_3), 좌표 없음(400 ADDRESS_400_2),
	 *                          행안부 장애(503 ADDRESS_503_2)
	 */
	public NearestStationResponse nearestStation(String addressKey) {
		Point location = addressLocator.locate(addressKey);
		StationSearchResponse station = stationService.findNearest(location)
			.map(nearest -> StationSearchResponse.of(stationService.groupOf(nearest)))
			.orElse(null);
		return new NearestStationResponse(station);
	}
}
