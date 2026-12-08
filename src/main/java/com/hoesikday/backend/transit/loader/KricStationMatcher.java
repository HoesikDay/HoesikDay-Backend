package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.transit.kric.KricRouteStation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * KRIC 역(운영기관·노선·역 코드)을 우리 역(subway_stations, 이름 + 호선)에 연결한다.
 * <ul>
 *   <li>노선 코드는 우리 호선 이름으로 바꾼다 (K1 → 수인분당선)</li>
 *   <li>역 이름은 역 정제(scripts/stations/normalize.py)와 같이 괄호 부제와 끝의 "역"을 뗀다.
 *       KRIC은 가운뎃점을 마침표로 쓴다 (시청.용인대 → 시청·용인대). 마침표가 이름의 일부인 역(4.19민주묘지)도 있다</li>
 *   <li>이름이 바뀐 역 등은 별칭 표로 맞춘다</li>
 *   <li>연결되지 않는 역은 알고 있는 역(수도권 밖, 원본 오류로 뺀 역)만 넘어가고, 그 밖의 역이 있으면 적재를 멈춘다.
 *       새로 생긴 역이나 이름이 바뀐 역을 조용히 놓치지 않기 위해서다</li>
 * </ul>
 */
final class KricStationMatcher {

	/** 적재하는 노선 코드 → 우리 호선 이름. 자기부상(M1)은 역 데이터에서 뺐고, GTX-A(A)는 역이 아직 없다 */
	static final Map<String, String> LINES = Map.ofEntries(
		Map.entry("1", "1호선"),
		Map.entry("2", "2호선"),
		Map.entry("3", "3호선"),
		Map.entry("4", "4호선"),
		Map.entry("5", "5호선"),
		Map.entry("6", "6호선"),
		Map.entry("7", "7호선"),
		Map.entry("8", "8호선"),
		Map.entry("9", "9호선"),
		Map.entry("A1", "공항철도"),
		Map.entry("K1", "수인분당선"),
		Map.entry("K2", "경춘선"),
		Map.entry("K4", "경의중앙선"),
		Map.entry("K5", "경강선"),
		Map.entry("D1", "신분당선"),
		Map.entry("I1", "인천1호선"),
		Map.entry("I2", "인천2호선"),
		Map.entry("E1", "용인에버라인"),
		Map.entry("U1", "의정부경전철"),
		Map.entry("UI", "우이신설선"),
		Map.entry("G1", "김포골드라인"),
		Map.entry("WS", "서해선"),
		Map.entry("L1", "신림선")
	);

	/** (호선, KRIC 기본 이름) → 우리 역 이름 */
	private static final Map<String, String> ALIASES = Map.of(
		// 역 이름이 바뀌었다 (KRIC은 옛 이름, 우리 데이터는 새 이름)
		key("4호선", "신길온천"), "능길",
		key("수인분당선", "신길온천"), "능길",
		// 역 정제에서 같은 역번호의 두 이름 중 괄호 없는 이름을 남겼다 (7호선 이수 = 총신대입구(이수))
		key("7호선", "총신대입구"), "이수",
		// 역 이름이 바뀌었다 (KRIC은 새 이름, 우리 데이터는 옛 이름)
		key("인천2호선", "서해구청"), "서구청"
	);

	/** 연결되지 않아도 되는 역 (호선, KRIC 기본 이름) */
	private static final Set<String> EXPECTED_UNMATCHED = Set.of(
		// 수도권 밖이라 역 데이터에서 뺐다: 1호선 충남 구간, 경춘선 강원 구간
		key("1호선", "성환"), key("1호선", "직산"), key("1호선", "두정"), key("1호선", "천안"),
		key("1호선", "봉명"), key("1호선", "쌍용"), key("1호선", "아산"), key("1호선", "탕정"),
		key("1호선", "배방"), key("1호선", "온양온천"), key("1호선", "신창"),
		key("경춘선", "굴봉산"), key("경춘선", "백양리"), key("경춘선", "강촌"), key("경춘선", "김유정"),
		key("경춘선", "남춘천"), key("경춘선", "춘천"),
		// 원본 좌표 오류로 역 데이터에서 뺐다 (앞뒤 역이 바로 이어진다)
		key("5호선", "마곡"), key("경의중앙선", "양원"),
		// 원본 역사정보에 없다
		key("경의중앙선", "도라산"),
		// 역 데이터에서 경원선 청량리·회기는 1호선으로 합쳤다. 이 노선의 청량리·회기 역은 따로 없다
		key("수인분당선", "청량리"), key("경춘선", "청량리"), key("경춘선", "회기")
	);

	/** (이름, 호선) → 우리 역 ID */
	private final Map<String, Long> stationIds = new HashMap<>();

	KricStationMatcher(List<StationRow> stations) {
		for (StationRow station : stations) {
			stationIds.put(key(station.line(), station.name()), station.id());
		}
	}

	/** 우리 호선 이름. 적재하지 않는 노선 코드면 예외 */
	static String lineName(String lineCode) {
		String line = LINES.get(lineCode);
		if (line == null) {
			throw new IllegalStateException("호선 이름을 모르는 KRIC 노선 코드입니다: " + lineCode);
		}
		return line;
	}

	/** 우리 역 ID. 알고 있는 연결 안 되는 역이면 빈 값 */
	Optional<Long> match(KricRouteStation station) {
		String line = lineName(station.lineCode());
		String name = baseName(station.stationName());
		String target = ALIASES.getOrDefault(key(line, name), name);
		// 마침표가 이름의 일부인 역(4.19민주묘지)이 있어, 그대로 먼저 찾고 없을 때 가운뎃점으로 바꿔 찾는다 (시청.용인대)
		for (String candidate : List.of(target, target.replace('.', '·'))) {
			Long id = stationIds.get(key(line, candidate));
			if (id != null) {
				return Optional.of(id);
			}
		}
		if (EXPECTED_UNMATCHED.contains(key(line, name))) {
			return Optional.empty();
		}
		throw new UnmatchedStationsException(List.of(describe(station)));
	}

	/** 여러 역을 한꺼번에 연결한다. 모르는 역이 있으면 전부 모아 한 번에 알린다 */
	Map<KricRouteStation, Long> matchAll(List<KricRouteStation> stations) {
		Map<KricRouteStation, Long> matched = new HashMap<>();
		List<String> unknown = new ArrayList<>();
		for (KricRouteStation station : stations) {
			try {
				match(station).ifPresent(id -> matched.put(station, id));
			} catch (UnmatchedStationsException e) {
				unknown.addAll(e.stations());
			}
		}
		if (!unknown.isEmpty()) {
			throw new UnmatchedStationsException(unknown);
		}
		return matched;
	}

	/** 괄호 부제와 끝의 "역"을 뗀다 ("충정로(경기대입구)" → "충정로", "서울역" → "서울") */
	static String baseName(String kricName) {
		String name = kricName.replaceAll("\\(.*?\\)", "").strip();
		// 역 정제와 같이 세 글자 이상일 때만 뗀다 (두 글자 이름의 "역"은 이름의 일부일 수 있다)
		if (name.endsWith("역") && name.length() > 2) {
			name = name.substring(0, name.length() - 1);
		}
		return name.strip();
	}

	private static String describe(KricRouteStation station) {
		return "%s %s(%s, %s/%s/%s)".formatted(lineName(station.lineCode()), station.stationName(),
			baseName(station.stationName()), station.operatorCode(), station.lineCode(), station.stationCode());
	}

	private static String key(String line, String name) {
		return line + "|" + name;
	}

	/** 우리 역 한 줄 */
	record StationRow(long id, String name, String line, String region) {
	}

	/** 우리 역과 연결되지 않는, 알지 못하는 KRIC 역 */
	static class UnmatchedStationsException extends IllegalStateException {

		private final List<String> stations;

		UnmatchedStationsException(List<String> stations) {
			super("우리 역과 연결되지 않는 KRIC 역이 " + stations.size() + "개 있습니다. "
				+ "역 데이터나 KricStationMatcher의 별칭·제외 표를 확인하세요: " + stations);
			this.stations = List.copyOf(stations);
		}

		List<String> stations() {
			return stations;
		}
	}
}
