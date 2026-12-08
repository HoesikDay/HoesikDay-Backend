package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.transit.service.SubwayGraph;
import com.hoesikday.backend.transit.service.SubwayGraph.Reach;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import com.hoesikday.backend.vote.dto.VenueTravelTimesResponse;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import com.hoesikday.backend.vote.repository.VenueCandidateRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장소 후보별 이동 시간 (장소 탭의 회사에서 / 내 귀가 / 귀가 평균 / 최장).
 * <p>
 * 역 사이 지하철 시간만 계산한 추정치다 (도보·배차 간격·대기 시간 제외). 다익스트라 횟수는 후보 수와 상관없이
 * 회사 1번 + 귀가를 계산할 참석자 수만큼이다: 한 출발점에서 한 번 계산하면 모든 후보 역까지의 시간이 나온다.
 * <p>
 * 다른 참석자의 개별 귀가 시간과 이름은 주지 않는다 (사는 곳을 짐작할 수 없게, 집 주소는 본인만 본다는 결정과 같은 이유).
 * 요청마다 동기로 계산한다: Redis·Kafka를 붙이기 전의 응답 시간 기준값이다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VenueTravelTimeService {

	private final RoomAccess roomAccess;
	private final RoomMemberRepository roomMemberRepository;
	private final VenueCandidateRepository venueCandidateRepository;
	private final StationService stationService;
	private final SubwayGraph subwayGraph;

	/**
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 */
	public VenueTravelTimesResponse getTravelTimes(Long userId, Long roomId) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		List<VenueCandidate> candidates = venueCandidateRepository.findByRoom(room).stream()
			.sorted(Comparator.comparing(VenueCandidate::getId))
			.toList();
		if (candidates.isEmpty()) {
			return new VenueTravelTimesResponse(List.of());
		}

		Optional<Reach> fromOffice = nearestStationId(room.getOfficeLocation()).map(subwayGraph::from);
		Optional<Reach> myCommute = homeStationId(me.getUser()).map(subwayGraph::to);
		// 귀가 평균·최장: 지금 참석 중인 멤버 (나간 멤버·불참 멤버 제외). 나는 이미 계산했으면 다시 계산하지 않는다
		List<Reach> commutes = new ArrayList<>();
		for (RoomMember member : roomMemberRepository.findActiveMembersWithUser(room)) {
			if (!member.isAttending()) {
				continue;
			}
			Optional<Reach> commute = member.getId().equals(me.getId())
				? myCommute
				: homeStationId(member.getUser()).map(subwayGraph::to);
			commute.ifPresent(commutes::add);
		}

		return new VenueTravelTimesResponse(candidates.stream()
			.map(candidate -> toResponse(candidate, fromOffice, myCommute, commutes))
			.toList());
	}

	private static VenueTravelTimeResponse toResponse(VenueCandidate candidate, Optional<Reach> fromOffice,
		Optional<Reach> myCommute, List<Reach> commutes) {
		SubwayStation station = candidate.getStation();
		if (station == null) {
			// 가까운 역이 없는 음식점 후보: 지하철로 계산할 수 없다
			return new VenueTravelTimeResponse(candidate.getId(), null, null, null, null, 0);
		}
		// 역은 ID만 쓴다 (프록시를 초기화하지 않는다)
		long stationId = station.getId();
		List<Double> commuteMinutes = commutes.stream()
			.map(reach -> reach.minutes(stationId))
			.filter(OptionalDouble::isPresent)
			.map(OptionalDouble::getAsDouble)
			.toList();
		// 평균·최장은 반올림하기 전 값으로 계산한다
		OptionalDouble average = commuteMinutes.stream().mapToDouble(Double::doubleValue).average();
		OptionalDouble longest = commuteMinutes.stream().mapToDouble(Double::doubleValue).max();
		return new VenueTravelTimeResponse(
			candidate.getId(),
			fromOffice.map(reach -> round(reach.minutes(stationId))).orElse(null),
			myCommute.map(reach -> round(reach.minutes(stationId))).orElse(null),
			round(average),
			round(longest),
			commuteMinutes.size());
	}

	/** 집 역: 근처역으로 등록했으면 그 역, 주소로 등록했으면 그 좌표의 가장 가까운 역 (내 정보의 homeNearestStation과 같다) */
	private Optional<Long> homeStationId(User user) {
		if (user.getHomeType() == HomeType.STA) {
			return Optional.ofNullable(user.getHomeStation()).map(SubwayStation::getId);
		}
		return nearestStationId(user.getHomeLocation());
	}

	private Optional<Long> nearestStationId(Point location) {
		if (location == null) {
			return Optional.empty();
		}
		return stationService.findNearest(location).map(SubwayStation::getId);
	}

	private static Integer round(OptionalDouble minutes) {
		return minutes.isPresent() ? (int) Math.round(minutes.getAsDouble()) : null;
	}
}
