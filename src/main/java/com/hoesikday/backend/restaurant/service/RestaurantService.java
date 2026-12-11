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

/** 장소 후보로 올릴 음식점을 찾는다 (회식방의 장소 탭, 회식 만들기 단계) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RestaurantService {

	/** 한 페이지 결과 수 */
	public static final int PAGE_SIZE = 20;

	/** 가게의 가까운 역으로 볼 최대 거리 (미터). 이보다 멀면 "OO역"으로 부르기 어려워 역을 붙이지 않는다 */
	public static final double STATION_MAX_METERS = 2_000;

	/** 이 글자 수 이하 검색어는 이름 인덱스 대신 위치 인덱스로 찾는다 ({@link #isShortKeyword}) */
	static final int SHORT_KEYWORD_MAX_LENGTH = 2;

	private final RoomAccess roomAccess;
	private final RestaurantRepository restaurantRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final AddressLocator addressLocator;

	/**
	 * 이름으로 음식점을 찾는다. 회식 회사에서 가까운 순이고, 영업 중인 가게만 나온다.
	 * 검색어가 비어 있으면 빈 결과다 (입력할 때마다 호출하는 화면에서 오류 없이 쓸 수 있게).
	 *
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 */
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
	 * 회식방 없이 이름으로 음식점을 찾는다 (회식 만들기 단계). 회사 주소(addressKey)에서 가까운 순이다.
	 * 검색 규칙(이름 조건·정렬·페이지)은 {@link #search}와 같고, 기준 좌표만 회사 주소의 좌표다.
	 * 검색어가 비어 있으면 좌표도 찾지 않고 빈 결과다 (입력할 때마다 부르는 화면에서 행안부를 부르지 않게).
	 * <p>
	 * 트랜잭션을 열지 않는다: 행안부 좌표 API를 부르는 동안 DB 연결을 잡고 있지 않기 위해서다
	 * (클래스의 readOnly 트랜잭션은 시작할 때 연결을 가져온다). 검색 쿼리 하나만 읽으므로 트랜잭션이 필요 없다.
	 *
	 * @throws com.hoesikday.backend.address.exception.AddressException 식별값이 없거나 형식 틀림(400 ADDRESS_400_3),
	 *                                                                  좌표 없음(400 ADDRESS_400_2), 행안부 장애(503 ADDRESS_503_2)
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

	/** 이름에 검색어가 들어간 가게를 base에서 가까운 순으로 한 페이지. base가 null이면 이름순 */
	private SearchPage searchPage(String keyword, Point base, int page) {
		// 다음 페이지가 있는지 알기 위해 한 건 더 읽는다 (전체 개수를 세는 쿼리를 따로 돌리지 않는다)
		int limit = PAGE_SIZE + 1;
		int offset = (page - 1) * PAGE_SIZE;
		List<RestaurantSearchRow> rows;
		if (base != null && isShortKeyword(keyword)) {
			// 두 글자 이하는 이름 인덱스를 못 타므로 위치 인덱스로 가까운 가게부터 읽는다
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
	 * 이름 trigram 인덱스를 못 타는 검색어인지. trigram은 3글자 조각이라 '%곱창%'처럼 두 글자 이하면 조각이 없다.
	 * 글자 수는 코드 포인트로 센다 (한글 한 글자 = 1).
	 */
	static boolean isShortKeyword(String keyword) {
		return keyword.codePointCount(0, keyword.length()) <= SHORT_KEYWORD_MAX_LENGTH;
	}

	/** 한 페이지의 가게와 다음 페이지가 있는지 */
	private record SearchPage(List<RestaurantSearchRow> rows, boolean hasNext) {
	}

	/** ILIKE 패턴 '%검색어%'. 사용자가 입력한 %, _, \는 글자 그대로 찾도록 이스케이프한다 */
	public static String likePattern(String keyword) {
		String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
