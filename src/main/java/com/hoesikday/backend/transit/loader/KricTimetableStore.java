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
 * 노선별 역 목록과 시각표를 KRIC에서 받아 파일({dataDir}/weekday|holiday/{노선 코드}.json)로 저장.
 * 받기와 DB 저장을 나눠, 다시 적재할 때 API(약 800번, 수 분)를 다시 호출하지 않고 중간에 실패해도 받은 노선은 유지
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

	/** 저장된 파일이 없거나 refresh면 KRIC에서 받아 저장 */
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

	/** 쓰다가 멈춰도 반쯤 쓴 파일이 남지 않도록 임시 파일에 쓴 뒤 이동 */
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

	/** 노선 하나의 평일 또는 휴일 시각표 */
	record LineTimetable(String lineCode, LocalDateTime fetchedAt, List<StationTimetable> stations) {

		/** 그 요일 시각표가 없는 노선 */
		boolean hasNoStops() {
			return stations.stream().allMatch(station -> station.stops().isEmpty());
		}
	}

	record StationTimetable(KricRouteStation station, List<KricStop> stops) {
	}
}
