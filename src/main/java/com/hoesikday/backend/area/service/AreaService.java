package com.hoesikday.backend.area.service;

import com.hoesikday.backend.area.dto.AreaResponse;
import com.hoesikday.backend.area.dto.AreaRestaurantsResponse;
import com.hoesikday.backend.area.dto.AreasResponse;
import com.hoesikday.backend.area.service.AreaStations.Area;
import com.hoesikday.backend.restaurant.dto.RestaurantResponse;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.restaurant.repository.RestaurantRepository;
import com.hoesikday.backend.restaurant.repository.RestaurantRepository.RestaurantSearchRow;
import com.hoesikday.backend.restaurant.service.RestaurantService;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.transit.dto.StationSummaryResponse;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.exception.TransitErrorCode;
import com.hoesikday.backend.transit.exception.TransitException;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.transit.service.SubwayGraph;
import com.hoesikday.backend.transit.service.SubwayGraph.Reach;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import com.hoesikday.backend.vote.service.VoteRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 추천 동네 ("여기서 모이면 공평해요")와 동네 음식점 목록.
 * <p>
 * 동네 = 지하철역 묶음이다. 시간은 장소 후보 이동 시간의 우리 추정({@link com.hoesikday.backend.vote.service.VenueTravelEstimator})과
 * 같은 기준(역 사이 지하철 시간만, 같은 집 역)으로 계산한다. 확정 전 장소 후보는 카카오 시간(걷기·버스 포함)을 보여주므로
 * 후보로 올린 뒤의 숫자와는 다르다: 추천 카드의 숫자는 동네끼리 비교하는 추정치다 (#68 검증에서 순서는 카카오와 97% 일치).
 * 동네마다 참석자 수만큼 카카오를 부르면 하루 한도를 넘어 카카오로 바꾸지 않는다.
 * 다익스트라는 회식 회사 1번(내 출발 회사가 다른 역이면 1번 더) + 참석자 수만큼이고, 그 뒤 후보 역(약 300개)마다 배열을 읽기만 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AreaService {

	/** 추천 동네 최대 개수 */
	static final int MAX_AREAS = 5;

	/** 회사에서 이 시간(분) 안에 갈 수 있는 역만 추천한다. 퇴근하고 바로 모이는 자리라서 */
	static final double MAX_FROM_OFFICE_MINUTES = 30;

	private final RoomAccess roomAccess;
	private final RoomMemberRepository roomMemberRepository;
	private final StationService stationService;
	private final SubwayStationRepository subwayStationRepository;
	private final SubwayGraph subwayGraph;
	private final AreaStations areaStations;
	private final RestaurantRepository restaurantRepository;
	private final VenueCandidateRepository venueCandidateRepository;

	/**
	 * 귀가 평균이 짧은 동네 (같으면 최장이 짧은 순). 회식 회사에서 {@link #MAX_FROM_OFFICE_MINUTES}분 안이고 가게가 충분한 역만 본다.
	 * 고르는 조건과 순서는 회식 회사 기준이라 모든 멤버가 같은 목록을 보고, 보여주는 "회사에서 N분"만 내 출발 회사 기준이다.
	 * 다른 참석자의 개별 귀가 시간과 이름은 주지 않는다.
	 *
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 */
	public AreasResponse recommend(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();

		// 귀가 평균: 지금 참석 중이고 집 역이 있는 멤버 (나간 멤버·불참 멤버 제외, 이동 시간 API와 같다)
		List<Reach> commutes = new ArrayList<>();
		for (RoomMember member : roomMemberRepository.findActiveMembersWithUser(room)) {
			if (member.isAttending()) {
				stationService.homeStationId(member.getUser()).map(subwayGraph::to).ifPresent(commutes::add);
			}
		}
		if (commutes.isEmpty()) {
			return AreasResponse.empty();
		}

		// 회사 조건(30분 안)과 순서는 회식 회사 기준이다. 회사 좌표가 없는 예전 회식은 회사 조건 없이 고른다
		Optional<Long> roomOfficeStationId = stationService.nearestStationId(room.getOfficeLocation());
		Optional<Reach> fromOffice = roomOfficeStationId.map(subwayGraph::from);
		// 보여주는 시간은 내 출발 회사 기준이다. 회식 회사와 같은 역이면 다시 계산하지 않는다
		Optional<Long> myOfficeStationId = stationService.nearestStationId(me.departureOfficeLocation());
		Optional<Reach> fromMyOffice = myOfficeStationId.equals(roomOfficeStationId)
			? fromOffice
			: myOfficeStationId.map(subwayGraph::from);
		List<AreaResponse> areas = areaStations.all().stream()
			.map(area -> score(area, fromOffice, commutes))
			.flatMap(Optional::stream)
			.sorted(Comparator.comparingDouble(Scored::average)
				.thenComparingDouble(Scored::longest)
				.thenComparingDouble(Scored::fromOfficeOrZero)
				.thenComparingLong(scored -> scored.area().stationId()))
			.limit(MAX_AREAS)
			.map(scored -> scored.toResponse(fromMyOffice))
			.toList();
		return new AreasResponse(commutes.size(), areas);
	}

	/**
	 * 한 역의 점수. 회사에서 너무 멀거나, 갈 수 없는 참석자가 한 명이라도 있으면 빈 값이다
	 * (갈 수 있는 사람만으로 평균을 내면 그 역이 실제보다 좋아 보인다).
	 */
	private static Optional<Scored> score(Area area, Optional<Reach> fromOffice, List<Reach> commutes) {
		Double officeMinutes = null;
		if (fromOffice.isPresent()) {
			OptionalDouble minutes = fromOffice.get().minutes(area.stationId());
			if (minutes.isEmpty() || minutes.getAsDouble() > MAX_FROM_OFFICE_MINUTES) {
				return Optional.empty();
			}
			officeMinutes = minutes.getAsDouble();
		}
		double sum = 0;
		double longest = 0;
		for (Reach commute : commutes) {
			OptionalDouble minutes = commute.minutes(area.stationId());
			if (minutes.isEmpty()) {
				return Optional.empty();
			}
			sum += minutes.getAsDouble();
			longest = Math.max(longest, minutes.getAsDouble());
		}
		// 순위는 반올림하기 전 값으로 매긴다
		return Optional.of(new Scored(area, officeMinutes, sum / commutes.size(), longest));
	}

	/**
	 * 역 묶음 둘레 {@link AreaStations#RADIUS_METERS} 안의 영업 중인 가게를 역에서 가까운 순으로 한 페이지 준다.
	 * 추천 목록에 없는 역도 볼 수 있다.
	 *
	 * @param category null이면 모든 종류
	 * @param keyword  가게 이름 검색어 (API의 query) (부분 일치). 없거나 공백뿐이면 모든 가게
	 * @throws com.hoesikday.backend.room.exception.RoomException       참여 중이 아니면 404
	 * @throws com.hoesikday.backend.transit.exception.TransitException 역이 없으면 404
	 */
	public AreaRestaurantsResponse restaurants(Long userId, Long roomId, Long stationId, RestaurantCategory category,
		String keyword, int page) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		SubwayStation station = subwayStationRepository.findById(stationId)
			.orElseThrow(() -> new TransitException(TransitErrorCode.SUBWAY_STATION_NOT_FOUND));

		int pageSize = RestaurantService.PAGE_SIZE;
		// 다음 페이지가 있는지 알기 위해 한 건 더 읽는다 (음식점 검색과 같다)
		List<RestaurantSearchRow> rows = restaurantRepository.findAroundStation(stationId,
			AreaStations.RADIUS_METERS, category == null ? null : category.name(), likePatternOrNull(keyword),
			RestaurantService.STATION_MAX_METERS, pageSize + 1, (page - 1) * pageSize);
		Set<Long> added = venueCandidateRepository.findRestaurantIds(room.getId());
		List<RestaurantResponse> restaurants = rows.stream()
			.limit(pageSize)
			.map(row -> RestaurantResponse.of(row, added.contains(row.getId())))
			.toList();
		return new AreaRestaurantsResponse(StationSummaryResponse.of(stationService.representativeOf(station)),
			page, rows.size() > pageSize, VoteRules.canAddCandidatesNow(me), restaurants);
	}

	/** 검색어가 없거나 공백뿐이면 null(모든 가게), 아니면 이름 검색 패턴 */
	private static String likePatternOrNull(String keyword) {
		String stripped = keyword == null ? "" : keyword.strip();
		return stripped.isEmpty() ? null : RestaurantService.likePattern(stripped);
	}

	/** 순위를 매기는 반올림 전 값 (fromOffice는 회식 회사에서의 시간, 회사 좌표가 없으면 null) */
	private record Scored(Area area, Double fromOffice, double average, double longest) {

		double fromOfficeOrZero() {
			return fromOffice == null ? 0 : fromOffice;
		}

		/**
		 * @param fromMyOffice 내 출발 회사의 가까운 역에서의 시간. 그 역이 없거나 이 역까지 지하철로 이어지지 않으면
		 *                     fromOfficeMinutes는 null이다 (이 역은 회식 회사 기준으로 골랐으므로 나에게선 이어지지 않을 수 있다)
		 */
		AreaResponse toResponse(Optional<Reach> fromMyOffice) {
			OptionalDouble myOfficeMinutes = fromMyOffice
				.map(reach -> reach.minutes(area.stationId()))
				.orElse(OptionalDouble.empty());
			return new AreaResponse(area.stationId(), area.name(),
				myOfficeMinutes.isPresent() ? (int) Math.round(myOfficeMinutes.getAsDouble()) : null,
				(int) Math.round(average), (int) Math.round(longest));
		}
	}
}
