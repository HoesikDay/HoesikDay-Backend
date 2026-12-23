package com.hoesikday.backend.restaurant.service;

import com.hoesikday.backend.address.service.AddressLocator;
import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.restaurant.dto.NearbyRestaurantResponse;
import com.hoesikday.backend.restaurant.dto.NearbyRestaurantSearchResponse;
import com.hoesikday.backend.restaurant.dto.RestaurantResponse;
import com.hoesikday.backend.restaurant.dto.RestaurantSearchResponse;
import com.hoesikday.backend.restaurant.repository.RestaurantRepository;
import com.hoesikday.backend.restaurant.repository.RestaurantRepository.RestaurantSearchRow;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import com.hoesikday.backend.vote.service.VoteRules;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RestaurantService {

	public static final int PAGE_SIZE = 20;

	/** 가게의 가까운 역으로 볼 최대 거리, 이보다 멀면 역 표시 제외 */
	public static final double STATION_MAX_METERS = 2_000;

	/** 이 글자 수 이하 검색어는 이름 인덱스 대신 위치 인덱스로 검색 */
	static final int SHORT_KEYWORD_MAX_LENGTH = 2;

	private final RoomAccess roomAccess;
	private final RestaurantRepository restaurantRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final AddressLocator addressLocator;

	/** 회식 회사에서 가까운 순. 입력할 때마다 호출되므로 검색어가 비어 있으면 오류 대신 빈 결과 */
	public RestaurantSearchResponse search(Long userId, Long roomId, String query, int page) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		boolean canAdd = VoteRules.canAddCandidatesNow(me);
		String keyword = query == null ? "" : query.strip();
		if (keyword.isEmpty()) {
			return RestaurantSearchResponse.empty(page, canAdd);
		}

		SearchPage result = searchPage(keyword, room.getOfficeLocation(), page);
		Set<Long> added = venueCandidateRepository.findRestaurantIds(room.getId());
		List<RestaurantResponse> restaurants = result.rows().stream()
			.map(row -> RestaurantResponse.of(row, added.contains(row.getId())))
			.toList();
		return new RestaurantSearchResponse(page, result.hasNext(), canAdd, restaurants);
	}

	/**
	 * 회식 만들기 단계용, 회사 주소에서 가까운 순. 검색어가 비어 있으면 행안부 호출 없이 빈 결과.
	 * 행안부 좌표 API를 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 미사용
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public NearbyRestaurantSearchResponse searchNearAddress(String addressKey, String query, int page) {
		String keyword = query == null ? "" : query.strip();
		if (keyword.isEmpty()) {
			return NearbyRestaurantSearchResponse.empty(page);
		}

		Point office = addressLocator.locate(addressKey);
		SearchPage result = searchPage(keyword, office, page);
		return new NearbyRestaurantSearchResponse(page, result.hasNext(),
			result.rows().stream().map(NearbyRestaurantResponse::of).toList());
	}

	/** base에서 가까운 순으로 한 페이지, base가 null이면 이름순 */
	private SearchPage searchPage(String keyword, Point base, int page) {
		// 전체 개수를 세지 않고 다음 페이지 여부를 알기 위해 한 건 더 조회
		int limit = PAGE_SIZE + 1;
		int offset = (page - 1) * PAGE_SIZE;
		List<RestaurantSearchRow> rows;
		if (base != null && isShortKeyword(keyword)) {
			// 두 글자 이하는 이름 인덱스를 못 타므로 위치 인덱스로 가까운 가게부터 조회
			rows = restaurantRepository.searchNearByDistanceIndex(likePattern(keyword), GeoPoints.latitude(base),
				GeoPoints.longitude(base), STATION_MAX_METERS, limit, offset);
		} else {
			rows = restaurantRepository.searchNear(likePattern(keyword),
				base == null ? null : GeoPoints.latitude(base), base == null ? null : GeoPoints.longitude(base),
				STATION_MAX_METERS, limit, offset);
		}
		return new SearchPage(rows.stream().limit(PAGE_SIZE).toList(), rows.size() > PAGE_SIZE);
	}

	/**
	 * trigram은 3글자 조각이라 '%곱창%'처럼 두 글자 이하면 이름 인덱스 사용 불가.
	 * 글자 수는 코드 포인트 기준 (한글 한 글자 = 1)
	 */
	static boolean isShortKeyword(String keyword) {
		return keyword.codePointCount(0, keyword.length()) <= SHORT_KEYWORD_MAX_LENGTH;
	}

	private record SearchPage(List<RestaurantSearchRow> rows, boolean hasNext) {
	}

	/** ILIKE 패턴 '%검색어%'. 입력한 %, _, \는 글자 그대로 찾도록 이스케이프 */
	public static String likePattern(String keyword) {
		String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
