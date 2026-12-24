package com.hoesikday.backend.transit.service;

import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.global.text.HangulSearchPattern;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.entity.StationRegion;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StationService {

	/** 역·지역 묶음 기준 */
	static final int MAX_RESULTS = 20;

	/** 근처역으로 볼 최대 거리 */
	static final double NEAREST_MAX_METERS = 10_000;

	private final SubwayStationRepository subwayStationRepository;

	/**
	 * 초성(ㄱㄴ → 강남)과 입력 중인 마지막 글자(가 → 강남)까지 검색, 같은 이름·지역의 역은 한 묶음.
	 * 순서: 검색어와 같은 역 → 검색어로 시작 → 검색어 포함, 같은 순위는 짧은 이름부터.
	 * 입력할 때마다 호출되므로 검색어가 비어 있으면 오류 대신 빈 목록
	 */
	public List<StationSearchResponse> search(String query) {
		String keyword = normalize(query);
		if (keyword.isEmpty()) {
			return List.of();
		}

		HangulSearchPattern pattern = HangulSearchPattern.of(keyword);
		Map<Group, List<SubwayStation>> groups = subwayStationRepository.findByNameMatching(pattern.regex()).stream()
			.collect(Collectors.groupingBy(station -> new Group(station.getName(), station.getRegion()),
				LinkedHashMap::new, Collectors.toList()));

		return groups.values().stream()
			.map(StationSearchResponse::of)
			.sorted(Comparator.comparingInt((StationSearchResponse r) -> matchRank(r.name(), pattern))
				.thenComparingInt(r -> r.name().length())
				.thenComparing(StationSearchResponse::name)
				.thenComparing(StationSearchResponse::region))
			.limit(MAX_RESULTS)
			.toList();
	}

	/** 좌표에서 가장 가까운 역 묶음의 대표 역, NEAREST_MAX_METERS 안에 없으면 빈 값 */
	public Optional<SubwayStation> findNearest(Point location) {
		return subwayStationRepository.findNearest(
				GeoPoints.latitude(location), GeoPoints.longitude(location), NEAREST_MAX_METERS)
			.map(this::representativeOf);
	}

	/**
	 * 사용자 ID → 집 역 ID. 근처역으로 등록했으면 그 역, 주소로 등록했으면 가장 가까운 역, 둘 다 없으면 결과에서 제외.
	 * 이동 시간과 추천 동네가 같은 기준을 쓰도록 여기서만 결정
	 */
	public Map<Long, Long> homeStationIds(Collection<User> users) {
		Map<Long, Long> stationIds = new HashMap<>();
		List<Long> addressUserIds = new ArrayList<>();
		for (User user : users) {
			if (user.getHomeType() == HomeType.STA) {
				Optional.ofNullable(user.getHomeStation())
					.ifPresent(station -> stationIds.put(user.getId(), station.getId()));
			} else if (user.getHomeLocation() != null) {
				addressUserIds.add(user.getId());
			}
		}
		if (!addressUserIds.isEmpty()) {
			subwayStationRepository.findNearestToHomes(addressUserIds, NEAREST_MAX_METERS)
				.forEach(home -> stationIds.put(home.getUserId(), home.getStationId()));
		}
		return stationIds;
	}

	/** 좌표가 없으면 빈 값 */
	public Optional<Long> nearestStationId(Point location) {
		if (location == null) {
			return Optional.empty();
		}
		return findNearest(location).map(SubwayStation::getId);
	}

	/** 같은 이름·지역 묶음의 대표 역 (가장 작은 ID, 역 검색의 stationId와 동일) */
	public SubwayStation representativeOf(SubwayStation station) {
		return groupOf(station).stream()
			.min(Comparator.comparing(SubwayStation::getId))
			.orElse(station);
	}

	/** 호선만 다른 같은 역 */
	public List<SubwayStation> groupOf(SubwayStation station) {
		return subwayStationRepository.findByNameAndRegion(station.getName(), station.getRegion());
	}

	/**
	 * 저장된 이름에는 "역"이 없어 공백과 끝의 "역" 제거 ("강남 역" → "강남").
	 * "역삼"처럼 짧은 검색어를 위해 세 글자 이상일 때만 제거
	 */
	static String normalize(String query) {
		if (query == null) {
			return "";
		}
		String keyword = query.replaceAll("\s+", "");
		if (keyword.length() > 2 && keyword.endsWith("역")) {
			keyword = keyword.substring(0, keyword.length() - 1);
		}
		return keyword;
	}

	/** 0: 검색어와 같음, 1: 검색어로 시작, 2: 검색어 포함 */
	private static int matchRank(String name, HangulSearchPattern pattern) {
		if (pattern.matchesWhole(name)) {
			return 0;
		}
		return pattern.matchesStart(name) ? 1 : 2;
	}

	private record Group(String name, StationRegion region) {
	}
}
