package com.hoesikday.backend.transit.service;

import com.hoesikday.backend.global.geo.GeoPoints;
import com.hoesikday.backend.global.text.HangulSearchPattern;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.entity.StationRegion;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.user.entity.HomeType;
import com.hoesikday.backend.user.entity.User;
import java.util.Comparator;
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

	/** 검색 결과 최대 개수 (역·지역 묶음 기준) */
	static final int MAX_RESULTS = 20;

	/** 근처역으로 볼 최대 거리 (미터). 이보다 멀면 근처역이 없다고 본다 */
	static final double NEAREST_MAX_METERS = 10_000;

	private final SubwayStationRepository subwayStationRepository;

	/**
	 * 이름으로 역을 찾는다. 같은 이름·같은 지역의 역은 호선과 상관없이 하나로 묶는다.
	 * 초성(ㄱㄴ → 강남)과 덜 친 마지막 글자(가 → 강남, 간 → 가능)까지 찾는다 ({@link HangulSearchPattern}).
	 * 순서: 이름이 검색어와 같은 역 → 검색어로 시작하는 역 → 검색어가 들어간 역, 같은 순위 안에서는 짧은 이름부터.
	 * 초성으로 찾아도 같은 기준이다 (ㄱㄴ: 강남 → 강남구청 → 신강남…).
	 * 검색어가 비어 있으면 빈 목록이다 (입력할 때마다 호출하는 화면에서 오류 없이 쓸 수 있게).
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

	/**
	 * 좌표에서 가장 가까운 역 (같은 이름·지역 묶음의 대표 역). 집 주소의 근처역을 정할 때 쓴다.
	 *
	 * @return {@link #NEAREST_MAX_METERS} 안에 역이 없으면 빈 값 (수도권 밖 주소 등)
	 */
	public Optional<SubwayStation> findNearest(Point location) {
		return subwayStationRepository.findNearest(
				GeoPoints.latitude(location), GeoPoints.longitude(location), NEAREST_MAX_METERS)
			.map(this::representativeOf);
	}

	/**
	 * 집 역: 근처역으로 등록했으면 그 역, 주소로 등록했으면 그 좌표의 가장 가까운 역 (내 정보의 homeNearestStation과 같다).
	 * 장소 후보 이동 시간과 추천 동네가 같은 기준으로 귀가 시간을 계산하도록 여기 한 곳에서 정한다.
	 *
	 * @return 집 정보가 없거나 가까운 역이 없으면 빈 값
	 */
	public Optional<Long> homeStationId(User user) {
		if (user.getHomeType() == HomeType.STA) {
			return Optional.ofNullable(user.getHomeStation()).map(SubwayStation::getId);
		}
		return nearestStationId(user.getHomeLocation());
	}

	/** 좌표의 가장 가까운 역 ID ({@link #findNearest}). 좌표가 없으면 빈 값 */
	public Optional<Long> nearestStationId(Point location) {
		if (location == null) {
			return Optional.empty();
		}
		return findNearest(location).map(SubwayStation::getId);
	}

	/** 같은 이름·지역 묶음의 대표 역 (가장 작은 ID, 역 검색의 stationId와 같다) */
	public SubwayStation representativeOf(SubwayStation station) {
		return groupOf(station).stream()
			.min(Comparator.comparing(SubwayStation::getId))
			.orElse(station);
	}

	/** 같은 이름·지역의 역들 (호선만 다른 같은 역) */
	public List<SubwayStation> groupOf(SubwayStation station) {
		return subwayStationRepository.findByNameAndRegion(station.getName(), station.getRegion());
	}

	/**
	 * 검색어를 역 이름 형식에 맞춘다: 공백을 지우고, 끝의 "역"을 뗀다 ("강남 역" → "강남").
	 * 저장된 이름은 "역"을 뗀 기본 이름이라 "강남역"을 그대로 찾으면 아무것도 나오지 않는다.
	 * "역"은 세 글자 이상일 때만 뗀다: "역" 한 글자나 두 글자 검색어("역삼")는 그대로 둔다.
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

	/** 0: 이름이 검색어와 같다, 1: 검색어로 시작한다, 2: 검색어가 들어 있다 */
	private static int matchRank(String name, HangulSearchPattern pattern) {
		if (pattern.matchesWhole(name)) {
			return 0;
		}
		return pattern.matchesStart(name) ? 1 : 2;
	}

	private record Group(String name, StationRegion region) {
	}
}
