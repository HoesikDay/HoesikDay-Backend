package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomProgress;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.route.dto.RouteDirection;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.vote.entity.VenueCandidate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가는 길의 출발·도착 위치 조회.
 * 카카오를 기다리는 동안 DB 연결을 잡지 않도록, 읽기 트랜잭션을 여기서 끝내고 위치는 LatLng로 복사해 전달
 */
@Component
@RequiredArgsConstructor
public class RouteEndpointReader {

	static final String OFFICE_NAME = "회사";
	static final String HOME_NAME = "집";

	private final RoomAccess roomAccess;
	private final Clock clock;

	/** 이름은 카카오맵 링크용. homeDeparture는 택시를 타는 시각(회식이 끝나는 일시), 회사에서 가는 길이거나 시작 시간이 없으면 null */
	public record Ends(LatLng from, String fromName, LatLng to, String toName, LocalDateTime homeDeparture) {
	}

	@Transactional(readOnly = true)
	public Ends read(Long userId, Long roomId, RouteDirection direction) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		VenueCandidate venue = room.getConfirmedVenue();
		if (venue == null) {
			throw new RouteException(RouteErrorCode.NOT_CONFIRMED);
		}
		// 지난 회식은 길을 볼 일이 없어 카카오 한도 절약
		if (RoomProgress.of(room.confirmedDate(), LocalDate.now(clock)) == RoomProgress.DONE) {
			throw new RouteException(RouteErrorCode.ROOM_DONE);
		}
		LatLng place = venueLocation(venue)
			.orElseThrow(() -> new RouteException(RouteErrorCode.LOCATION_UNKNOWN));

		if (direction == RouteDirection.PLACE) {
			// 내 출발 회사, 좌표가 없으면 회식 회사
			Point office = me.departureOfficeLocation();
			if (office == null) {
				throw new RouteException(RouteErrorCode.LOCATION_UNKNOWN);
			}
			return new Ends(LatLng.of(office), OFFICE_NAME, place, venue.getName(), null);
		}
		LatLng home = homeLocation(me.getUser())
			.orElseThrow(() -> new RouteException(RouteErrorCode.HOME_REQUIRED));
		return new Ends(place, venue.getName(), home, HOME_NAME, room.confirmedEndAt());
	}

	/** 검색한 가게는 가게 좌표, 직접 입력이거나 가게가 폐업했으면 고른 역 좌표 */
	private static Optional<LatLng> venueLocation(VenueCandidate venue) {
		if (venue.getRestaurant() != null && venue.getRestaurant().getLocation() != null) {
			return Optional.of(LatLng.of(venue.getRestaurant().getLocation()));
		}
		return Optional.ofNullable(venue.getStation()).map(SubwayStation::getLocation).map(LatLng::of);
	}

	/** 근처역으로 등록했으면 역 좌표, 주소로 등록했으면 주소 좌표 */
	private static Optional<LatLng> homeLocation(User user) {
		if (user.getHomeType() == HomeType.STA) {
			return Optional.ofNullable(user.getHomeStation()).map(SubwayStation::getLocation).map(LatLng::of);
		}
		return Optional.ofNullable(user.getHomeLocation()).map(LatLng::of);
	}
}
