package com.hoesikday.backend.transit.loader;

import com.hoesikday.backend.transit.entity.DayType;
import com.hoesikday.backend.transit.kric.KricClient;
import com.hoesikday.backend.transit.kric.KricDayType;
import com.hoesikday.backend.transit.kric.KricRouteStation;
import com.hoesikday.backend.transit.kric.KricStop;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 노선별 역 목록 + 시각표를 KRIC에서 받아 파일({dataDir}/weekday|holiday/{노선 코드}.json)로 저장하고 읽는다.
 * <p>
 * 받기(API 호출 약 800번, 수 분)와 넣기(DB)를 나눈다: 구간 규칙을 고쳐 다시 적재할 때 API를 다시 부르지 않고,
 * 받는 중에 실패해도 다 받은 노선은 남는다. 평일 시각표는 구간과 막차에, 휴일 시각표는 휴일 막차에 쓴다.
 * 휴일 시각표가 없는 노선(2호선)은 역마다 빈 시각표로 저장된다.
 */
@Slf4j
class KricTimetableStore {

	private final KricClient kricClient;
	private final JsonMapper jsonMapper;
	private final Path dataDir;

	KricTimetableStore(KricClient kricClient, JsonMapper jsonMapper, Path dataDir) {
		this.kricClient = kricClient;
		this.jsonMapper = jsonMapper;
		this.dataDir = dataDir;
	}

	/** 저장된 파일이 있으면 읽고, 없거나 refresh면 KRIC에서 받아 저장한 뒤 돌려준다 */
	LineTimetable load(String lineCode, DayType dayType, boolean refresh) {
		Path file = dataDir.resolve(dayType.name().toLowerCase(Locale.ROOT)).resolve(lineCode + ".json");
		if (!refresh && Files.isRegularFile(file)) {
			return jsonMapper.readValue(file.toFile(), LineTimetable.class);
		}
		LineTimetable fetched = fetch(lineCode, dayType);
		save(file, fetched);
		return fetched;
	}

	private LineTimetable fetch(String lineCode, DayType dayType) {
		if (!kricClient.hasServiceKey()) {
			throw new IllegalStateException("KRIC 서비스 키가 없습니다. .env의 KRIC_API_KEY를 확인하세요.");
		}
		List<KricRouteStation> route = kricClient.routeStations(lineCode);
		if (route.isEmpty()) {
			throw new IllegalStateException("KRIC 노선정보에 역이 없습니다: 노선 코드 " + lineCode);
		}
		log.info("  {} {} 시각표 받는 중: 역 {}개", KricStationMatcher.lineName(lineCode), dayType, route.size());
		KricDayType kricDayType = dayType == DayType.HOLIDAY ? KricDayType.HOLIDAY : KricDayType.WEEKDAY;
		List<StationTimetable> stations = new ArrayList<>();
		for (KricRouteStation station : route) {
			stations.add(new StationTimetable(station, kricClient.timetable(station, kricDayType)));
		}
		return new LineTimetable(lineCode, LocalDateTime.now(), stations);
	}

	/** 임시 파일에 다 쓴 뒤 옮긴다: 쓰다가 멈춰도 반쯤 쓴 파일이 남지 않는다 */
	private void save(Path file, LineTimetable timetable) {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			jsonMapper.writeValue(temp.toFile(), timetable);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			throw new UncheckedIOException("KRIC 시각표를 저장하지 못했습니다: " + file, e);
		}
	}

	/**
	 * 노선 하나의 시각표 (평일 또는 휴일)
	 *
	 * @param fetchedAt 받은 시각 (언제 데이터인지 확인용)
	 */
	record LineTimetable(String lineCode, LocalDateTime fetchedAt, List<StationTimetable> stations) {

		/** 정차가 하나도 없다 (그 요일 시각표가 없는 노선) */
		boolean hasNoStops() {
			return stations.stream().allMatch(station -> station.stops().isEmpty());
		}
	}

	/** 역 하나와 그 역의 시각표 */
	record StationTimetable(KricRouteStation station, List<KricStop> stops) {
	}
}
