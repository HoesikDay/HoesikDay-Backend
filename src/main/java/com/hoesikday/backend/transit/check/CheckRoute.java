package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.transit.check.CheckPoint.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 잴 경로 하나. 장소 탭의 두 숫자와 같다: 회사 → 후보 가게(회사에서), 후보 가게 → 집(귀가)
 *
 * @param venue 이 경로의 후보 가게 (같은 방·같은 방향 경로끼리 빠른 순서를 비교할 때 쓴다)
 */
public record CheckRoute(int room, Direction direction, CheckPoint from, CheckPoint to, CheckPoint venue) {

	public enum Direction {
		OFFICE_TO_VENUE,
		VENUE_TO_HOME
	}

	/**
	 * 방마다 회사 → 가게 전부, 가게 → 집 전부를 만든다.
	 *
	 * @throws IllegalArgumentException 회사나 집이 없거나 두 개 이상인 방
	 */
	public static List<CheckRoute> of(List<CheckPoint> points) {
		Map<Integer, List<CheckPoint>> rooms = new TreeMap<>();
		points.forEach(point -> rooms.computeIfAbsent(point.room(), room -> new ArrayList<>()).add(point));

		List<CheckRoute> routes = new ArrayList<>();
		rooms.forEach((room, roomPoints) -> {
			CheckPoint office = only(room, roomPoints, Role.OFFICE);
			CheckPoint home = only(room, roomPoints, Role.HOME);
			List<CheckPoint> venues = roomPoints.stream().filter(point -> point.role() == Role.VENUE).toList();
			venues.forEach(venue -> routes.add(new CheckRoute(room, Direction.OFFICE_TO_VENUE, office, venue, venue)));
			venues.forEach(venue -> routes.add(new CheckRoute(room, Direction.VENUE_TO_HOME, venue, home, venue)));
		});
		return routes;
	}

	private static CheckPoint only(int room, List<CheckPoint> points, Role role) {
		List<CheckPoint> matches = points.stream().filter(point -> point.role() == role).toList();
		if (matches.size() != 1) {
			throw new IllegalArgumentException("방 " + room + "에 " + role + "가 " + matches.size() + "개 있습니다 (1개여야 합니다).");
		}
		return matches.getFirst();
	}
}
