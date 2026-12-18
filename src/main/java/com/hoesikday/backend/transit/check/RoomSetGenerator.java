package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.restaurant.service.RestaurantService;
import com.hoesikday.backend.transit.check.CheckPoint.Role;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 검증할 가상 회식방을 DB에서 고른다. 방 하나 = 회사 1곳 + 후보 가게 5곳 + 집 1곳.
 * <ul>
 *   <li>회사·집이 있는 동네(역)는 아래 {@link #ROOMS}로 정한다: 업무 지구 6곳, 집은 서울·경기·인천과 배차가 긴 노선을 섞는다.
 *       방 6은 9호선 급행이 서는 역들로 만든다 (무작위로 뽑으면 급행 경로가 거의 나오지 않는다)</li>
 *   <li>회사·집은 그 역 좌표에서 무작위 방향·거리만큼 옮긴 지점이다 (회사 {@link #OFFICE_METERS}, 집 {@link #HOME_METERS} 안).
 *       음식점 데이터는 서울만 있어 경기·인천 집을 가게 자리로 고를 수 없다</li>
 *   <li>후보 가게는 서비스와 같은 조건이다: 폐업하지 않았고 {@link RestaurantService#STATION_MAX_METERS} 안에 역이 있는 가게.
 *       회사에서 {@link #VENUE_MIN_METERS}보다 가까운 가게는 뺀다 (걸어가는 거리라 지하철 추정을 확인할 수 없다)</li>
 *   <li>결과를 보고 고르지 않도록 무작위 값은 seed로 정한다: 가게는 {@code md5(id || seed || 방 번호)} 순서
 *       (방 번호를 섞어 방마다 다른 가게가 나온다), 회사·집 위치는 seed로 만든 난수.
 *       같은 DB·같은 seed면 같은 방이 나온다</li>
 * </ul>
 */
@Component
@Profile(TravelCheckRunner.PROFILE)
class RoomSetGenerator {

	static final int VENUES_PER_ROOM = 5;

	/** 회사: 역에서 이 거리 안 (업무 지구 안) */
	static final double OFFICE_METERS = 400;
	/** 집: 역에서 이 거리 안 (역까지 걷는 거리가 집마다 다르게) */
	static final double HOME_METERS = 1_500;
	/** 지정한 역의 후보 가게: 역에서 이 거리 안 */
	private static final double VENUE_NEAR_STATION_METERS = 900;
	/** 무작위 후보 가게: 회사에서 이 거리 안, {@link #VENUE_MIN_METERS}보다 멀리 */
	private static final double VENUE_MAX_METERS = 10_000;
	static final double VENUE_MIN_METERS = 1_500;

	private static final double METERS_PER_DEGREE_LATITUDE = 111_320;

	static final List<RoomSpec> ROOMS = List.of(
		new RoomSpec("강남", "노원", List.of()),
		new RoomSpec("광화문", "부평", List.of()),
		new RoomSpec("판교", "수원", List.of()),
		// 일산: 경의중앙선 (배차가 길다)
		new RoomSpec("구로디지털단지", "일산", List.of()),
		new RoomSpec("마곡나루", "의정부", List.of()),
		// 9호선 급행역만으로 만든 방
		new RoomSpec("여의도", "가양", List.of("노량진", "동작", "고속터미널", "신논현", "선정릉")));

	private static final String STATION_SQL = """
		SELECT ST_Y(location::geometry) AS latitude, ST_X(location::geometry) AS longitude
		  FROM subway_stations
		 WHERE name = :station
		 ORDER BY id
		 LIMIT 1
		""";

	private static final String NEAR_STATION_SQL = """
		SELECT r.display_name, ST_Y(r.location::geometry) AS latitude, ST_X(r.location::geometry) AS longitude
		  FROM restaurants r
		 WHERE r.closed_at IS NULL
		   AND EXISTS (SELECT 1 FROM subway_stations s
		                WHERE s.name = :station AND ST_DWithin(r.location, s.location, :meters))
		 ORDER BY md5(r.id::text || :seed || :room)
		 LIMIT 1
		""";

	private static final String VENUES_SQL = """
		SELECT r.display_name, ST_Y(r.location::geometry) AS latitude, ST_X(r.location::geometry) AS longitude
		  FROM restaurants r
		 WHERE r.closed_at IS NULL
		   AND ST_DWithin(r.location, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography, :maxMeters)
		   AND NOT ST_DWithin(r.location, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography, :minMeters)
		   AND EXISTS (SELECT 1 FROM subway_stations s WHERE ST_DWithin(s.location, r.location, :stationMeters))
		 ORDER BY md5(r.id::text || :seed || :room)
		 LIMIT :limit
		""";

	private final NamedParameterJdbcTemplate jdbcTemplate;

	RoomSetGenerator(NamedParameterJdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	List<CheckPoint> generate(String seed) {
		Random random = new Random(seedNumber(seed));
		List<CheckPoint> points = new ArrayList<>();
		for (int i = 0; i < ROOMS.size(); i++) {
			int room = i + 1;
			RoomSpec spec = ROOMS.get(i);
			CheckPoint office = aroundStation(room, Role.OFFICE, spec.officeStation(), OFFICE_METERS, random,
				spec.officeStation() + " 근처 회사");
			points.add(office);
			if (spec.venueStations().isEmpty()) {
				points.addAll(randomVenues(room, office, seed));
			} else {
				for (String station : spec.venueStations()) {
					points.add(venueNearStation(room, station, seed));
				}
			}
			points.add(aroundStation(room, Role.HOME, spec.homeStation(), HOME_METERS, random,
				spec.homeStation() + " 근처 집"));
		}
		return points;
	}

	/** 역 좌표에서 무작위 방향으로 maxMeters 안의 지점 (원 안에 고르게 퍼지도록 거리는 √u 비율) */
	private CheckPoint aroundStation(int room, Role role, String station, double maxMeters, Random random,
		String label) {
		List<double[]> found = jdbcTemplate.query(STATION_SQL, new MapSqlParameterSource("station", station),
			(rs, row) -> new double[] {rs.getDouble("latitude"), rs.getDouble("longitude")});
		if (found.isEmpty()) {
			throw new IllegalStateException(station + "역이 없습니다. 역을 적재했는지 확인하세요.");
		}
		double[] origin = found.getFirst();
		double distance = maxMeters * Math.sqrt(random.nextDouble());
		double bearing = random.nextDouble() * 2 * Math.PI;
		double latitude = origin[0] + distance * Math.cos(bearing) / METERS_PER_DEGREE_LATITUDE;
		double longitude = origin[1]
			+ distance * Math.sin(bearing) / (METERS_PER_DEGREE_LATITUDE * Math.cos(Math.toRadians(origin[0])));
		return new CheckPoint(room, role, label, latitude, longitude);
	}

	private CheckPoint venueNearStation(int room, String station, String seed) {
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("station", station)
			.addValue("meters", VENUE_NEAR_STATION_METERS)
			.addValue("seed", seed)
			.addValue("room", String.valueOf(room));
		List<CheckPoint> found = jdbcTemplate.query(NEAR_STATION_SQL, params, (rs, row) -> new CheckPoint(room,
			Role.VENUE, RoomSetFile.sanitize(rs.getString("display_name")) + " (" + station + ")",
			rs.getDouble("latitude"), rs.getDouble("longitude")));
		if (found.isEmpty()) {
			throw new IllegalStateException(station + "역 근처 " + VENUE_NEAR_STATION_METERS + "m 안에 가게가 없습니다.");
		}
		return found.getFirst();
	}

	private List<CheckPoint> randomVenues(int room, CheckPoint office, String seed) {
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("latitude", office.latitude())
			.addValue("longitude", office.longitude())
			.addValue("maxMeters", VENUE_MAX_METERS)
			.addValue("minMeters", VENUE_MIN_METERS)
			.addValue("stationMeters", RestaurantService.STATION_MAX_METERS)
			.addValue("seed", seed)
			.addValue("room", String.valueOf(room))
			.addValue("limit", VENUES_PER_ROOM);
		List<CheckPoint> venues = jdbcTemplate.query(VENUES_SQL, params, (rs, row) -> new CheckPoint(room, Role.VENUE,
			RoomSetFile.sanitize(rs.getString("display_name")), rs.getDouble("latitude"), rs.getDouble("longitude")));
		if (venues.size() < VENUES_PER_ROOM) {
			throw new IllegalStateException("방 " + room + "의 후보 가게가 " + venues.size() + "곳뿐입니다.");
		}
		return venues;
	}

	/** seed 문자열 → 난수 시작값 (String.hashCode와 달리 JVM 구현과 상관없이 고정된 CRC32) */
	private static long seedNumber(String seed) {
		CRC32 crc = new CRC32();
		crc.update(seed.getBytes(StandardCharsets.UTF_8));
		return crc.getValue();
	}

	/**
	 * @param officeStation 회사가 있는 역
	 * @param homeStation   집이 있는 역
	 * @param venueStations 후보 가게를 고를 역들. 비어 있으면 회사 주변 서울 가게에서 무작위로 고른다
	 */
	record RoomSpec(String officeStation, String homeStation, List<String> venueStations) {
	}
}
