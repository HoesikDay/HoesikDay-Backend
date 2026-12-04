package com.hoesikday.backend.transit.dto;

import com.hoesikday.backend.transit.entity.StationRegion;
import com.hoesikday.backend.transit.entity.SubwayStation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Comparator;
import java.util.List;

/**
 * 역 검색 결과 한 건: 같은 이름·같은 지역의 역을 호선과 상관없이 하나로 묶는다 (강남 = 2호선 + 신분당선)
 *
 * @param stationId   대표 역 ID (묶음 중 가장 작은 ID). 집 근처역 등으로 저장할 때 쓴다
 * @param name        역 이름 ("강남"). 화면에서 "역"을 붙여 보여준다
 * @param region      지역 코드. 이름이 같은 다른 역을 구분한다 (양평: 5호선 서울, 경의중앙선 경기)
 * @param regionLabel 지역 한글 이름 ("서울")
 * @param lines       지나는 호선
 */
@Schema(description = "역 검색 결과 (같은 이름·같은 지역의 역 묶음)")
public record StationSearchResponse(
	@Schema(description = "대표 역 ID (묶음 중 가장 작은 ID). 집 근처역 등으로 저장할 때 쓴다", example = "19")
	Long stationId,
	@Schema(description = "역 이름. 화면에서 \"역\"을 붙여 보여준다", example = "강남")
	String name,
	@Schema(description = "지역 코드", example = "SEOUL")
	StationRegion region,
	@Schema(description = "지역 한글 이름", example = "서울")
	String regionLabel,
	@Schema(description = "지나는 호선", example = "[\"2호선\", \"신분당선\"]")
	List<String> lines
) {

	/** stations: 이름·지역이 같은 역들 (비어 있지 않아야 한다) */
	public static StationSearchResponse of(List<SubwayStation> stations) {
		SubwayStation representative = stations.stream()
			.min(Comparator.comparing(SubwayStation::getId))
			.orElseThrow();
		List<String> lines = stations.stream()
			.map(SubwayStation::getLine)
			.sorted()
			.toList();
		return new StationSearchResponse(representative.getId(), representative.getName(),
			representative.getRegion(), representative.getRegion().getLabel(), lines);
	}
}
