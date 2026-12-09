package com.hoesikday.backend.restaurant.service;

import com.hoesikday.backend.global.geo.GeoPoints;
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
import org.springframework.transaction.annotation.Transactional;

/** 회식방에서 장소 후보로 올릴 음식점을 찾는다 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RestaurantService {

	/** 한 페이지 결과 수 */
	public static final int PAGE_SIZE = 20;

	/** 가게의 가까운 역으로 볼 최대 거리 (미터). 이보다 멀면 "OO역"으로 부르기 어려워 역을 붙이지 않는다 */
	public static final double STATION_MAX_METERS = 2_000;

	private final RoomAccess roomAccess;
	private final RestaurantRepository restaurantRepository;
	private final VenueCandidateRepository venueCandidateRepository;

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

		Point office = room.getOfficeLocation();
		// 다음 페이지가 있는지 알기 위해 한 건 더 읽는다 (전체 개수를 세는 쿼리를 따로 돌리지 않는다)
		List<RestaurantSearchRow> rows = restaurantRepository.searchNear(likePattern(keyword),
			office == null ? null : GeoPoints.latitude(office), office == null ? null : GeoPoints.longitude(office),
			STATION_MAX_METERS, PAGE_SIZE + 1, (page - 1) * PAGE_SIZE);
		boolean hasNext = rows.size() > PAGE_SIZE;

		Set<Long> added = venueCandidateRepository.findRestaurantIds(room.getId());
		List<RestaurantResponse> restaurants = rows.stream()
			.limit(PAGE_SIZE)
			.map(row -> RestaurantResponse.of(row, added.contains(row.getId())))
			.toList();
		return new RestaurantSearchResponse(page, hasNext, canAdd, restaurants);
	}

	/** ILIKE 패턴 '%검색어%'. 사용자가 입력한 %, _, \는 글자 그대로 찾도록 이스케이프한다 */
	public static String likePattern(String keyword) {
		String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
