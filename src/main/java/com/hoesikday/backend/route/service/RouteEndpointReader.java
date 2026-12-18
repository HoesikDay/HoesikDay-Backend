package com.hoesikday.backend.route.service;

import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.entity.RoomProgress;
import com.hoesikday.backend.room.service.RoomAccess;
import com.hoesikday.backend.route.client.LatLng;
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
 * 가는 길의 출발·도착 위치를 DB에서 읽는다.
 * <p>
 * 카카오 호출과 나눈 이유: 카카오 응답을 기다리는 동안(최대 몇 초) DB 연결을 잡고 있지 않게, 읽기 트랜잭션은 여기서 끝낸다.
 * 위치는 엔티티의 Point가 아니라 숫자({@link LatLng})로 복사해 돌려준다.
 */
@Component
@RequiredArgsConstructor
public class RouteEndpointReader {

	static final String OFFICE_NAME = "회사";
	static final String HOME_NAME = "집";

	private final RoomAccess roomAccess;
	private final Clock clock;

	/**
	 * 가는 길 양 끝. 이름은 카카오맵 링크에 출발·도착 이름으로 넣는다.
	 *
	 * @param homeDeparture 집에 가는 길일 때 택시를 타는 시각 = 회식이 끝나는 일시. 회사에서 가는 길이거나 시작 시간이 없으면 null
	 */
	public record Ends(LatLng from, String fromName, LatLng to, String toName, LocalDateTime homeDeparture) {
	}

	/**
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 * @throws RouteException 확정 전이면 409 ROUTE_409, 회식 날짜가 지났으면 409 ROUTE_409_2, 집 정보가 없으면 400 ROUTE_400_1, 회사·장소 위치를 모르면 400 ROUTE_400_2
	 */
	@Transactional(readOnly = true)
	public Ends read(Long userId, Long roomId, RouteDirection direction) {
		RoomMember me = roomAccess.activeMember(roomId, userId);
		Room room = me.getRoom();
		VenueCandidate venue = room.getConfirmedVenue();
		if (venue == null) {
			throw new RouteException(RouteErrorCode.NOT_CONFIRMED);
		}
		// 지난 회식은 길을 볼 일이 없어 카카오 한도를 쓰지 않는다
		if (RoomProgress.of(room.confirmedDate(), LocalDate.now(clock)) == RoomProgress.DONE) {
			throw new RouteException(RouteErrorCode.ROOM_DONE);
		}
		LatLng place = venueLocation(venue)
			.orElseThrow(() -> new RouteException(RouteErrorCode.LOCATION_UNKNOWN));

		if (direction == RouteDirection.PLACE) {
			// 내 출발 회사 (이 회식에서 고른 회사, 좌표가 없으면 회식 회사)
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

	/** 장소 좌표: 검색한 가게면 가게 좌표, 직접 입력이거나 가게가 폐업해 없으면 고른 역 좌표 */
	private static Optional<LatLng> venueLocation(VenueCandidate venue) {
		if (venue.getRestaurant() != null && venue.getRestaurant().getLocation() != null) {
			return Optional.of(LatLng.of(venue.getRestaurant().getLocation()));
		}
		return Optional.ofNullable(venue.getStation()).map(SubwayStation::getLocation).map(LatLng::of);
	}

	/** 집 좌표: 근처역으로 등록했으면 그 역 좌표, 주소로 등록했으면 주소 좌표 */
	private static Optional<LatLng> homeLocation(User user) {
		if (user.getHomeType() == HomeType.STA) {
			return Optional.ofNullable(user.getHomeStation()).map(SubwayStation::getLocation).map(LatLng::of);
		}
		return Optional.ofNullable(user.getHomeLocation()).map(LatLng::of);
	}
}
