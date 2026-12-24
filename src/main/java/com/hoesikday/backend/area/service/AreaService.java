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
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import com.hoesikday.backend.vote.service.VoteRules;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 추천 동네와 동네 음식점 목록. 시간은 역 사이 지하철 시간만 계산한 추정치로, 동네끼리 비교하는 용도.
 * 동네마다 참석자 수만큼 카카오를 호출하면 하루 한도를 넘으므로 카카오 시간은 미사용.
 * 다익스트라는 회사와 참석자 수만큼만 실행하고, 후보 역마다 결과 배열만 조회
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AreaService {

	static final int MAX_AREAS = 5;

	/** 퇴근 후 바로 모이는 자리라 회사에서 가까운 역만 추천 */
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
	 * 귀가 평균 → 최장 시간이 짧은 순.
	 * 모든 멤버가 같은 목록을 보도록 조건과 순서는 회식 회사 기준, 표시하는 시간만 내 출발 회사 기준.
	 * 다른 참석자의 개별 귀가 시간과 이름은 미포함
	 */
	public AreasResponse recommend(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();

		// 지금 참석 중이고 집 역이 있는 멤버만 포함 (이동 시간 API와 같은 기준)
		List<User> attending = roomMemberRepository.findActiveMembersWithUser(room).stream()
			.filter(RoomMember::isAttending)
			.map(RoomMember::getUser)
			.toList();
		List<Reach> commutes = stationService.homeStationIds(attending).values().stream()
			.map(subwayGraph::to)
			.toList();
		if (commutes.isEmpty()) {
			return AreasResponse.empty();
		}

		// 회사 좌표가 없는 예전 회식은 회사 조건 없이 선택
		Optional<Long> roomOfficeStationId = stationService.nearestStationId(room.getOfficeLocation());
		Optional<Reach> fromOffice = roomOfficeStationId.map(subwayGraph::from);
		// 표시하는 시간은 내 출발 회사 기준, 회식 회사와 같은 역이면 계산 결과 재사용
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
	 * 갈 수 있는 사람만으로 평균을 내면 실제보다 좋아 보이므로, 갈 수 없는 참석자가 있으면 빈 값.
	 * 회사에서 너무 먼 역도 빈 값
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
		// 순위는 반올림 전 값 기준
		return Optional.of(new Scored(area, officeMinutes, sum / commutes.size(), longest));
	}

	/**
	 * 역 묶음 1km 안의 영업 중인 가게를 가까운 순으로 조회, 추천 목록에 없는 역도 가능.
	 * category가 null이면 모든 종류, keyword가 없거나 공백이면 모든 가게
	 */
	public AreaRestaurantsResponse restaurants(Long userId, Long roomId, Long stationId, RestaurantCategory category,
		String keyword, int page) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		SubwayStation station = subwayStationRepository.findById(stationId)
			.orElseThrow(() -> new TransitException(TransitErrorCode.SUBWAY_STATION_NOT_FOUND));

		int pageSize = RestaurantService.PAGE_SIZE;
		// 다음 페이지 확인을 위해 한 건 더 조회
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

	/** 검색어가 없거나 공백이면 null (모든 가게) */
	private static String likePatternOrNull(String keyword) {
		String stripped = keyword == null ? "" : keyword.strip();
		return stripped.isEmpty() ? null : RestaurantService.likePattern(stripped);
	}

	/** 반올림 전 값. fromOffice는 회식 회사에서의 시간이며, 회사 좌표가 없으면 null */
	private record Scored(Area area, Double fromOffice, double average, double longest) {

		double fromOfficeOrZero() {
			return fromOffice == null ? 0 : fromOffice;
		}

		/** 회식 회사 기준으로 고른 역이라 내 출발 회사에서는 지하철로 이어지지 않을 수 있고, 이때 fromOfficeMinutes는 null */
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
