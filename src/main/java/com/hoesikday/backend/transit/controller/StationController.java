package com.hoesikday.backend.transit.controller;

import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.service.StationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "지하철역", description = "수도권(서울·경기·인천) 지하철역")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/stations")
public class StationController {

	private final StationService stationService;

	@Operation(
		summary = "역 이름 검색",
		description = """
			집 근처역 선택 등에 쓰는 역 검색입니다. 로그인 없이 호출할 수 있습니다.

			- 같은 이름·같은 지역의 역은 호선과 상관없이 한 건으로 묶습니다 (강남 = 2호선 + 신분당선).
			  이름이 같아도 지역이 다르면 따로 나옵니다 (양평: 서울 5호선, 경기 경의중앙선).
			- 검색어의 공백과 끝의 "역"은 무시합니다 ("강남 역" → "강남").
			- 초성으로도 찾습니다: `ㄱㄴ` → 강남, 광나루. 초성 한 글자(`ㄱ`)는 그 초성으로 시작하는 역만 찾습니다.
			- 입력 중인 마지막 글자까지 찾습니다: `가` → 강남, `강ㄴ` → 강남, `간` → 간석·가능, `고` → 광명, `닭` → 달… + ㄱ.
			- 기호(`%`, `_`, `·` 등)는 글자 그대로 찾습니다.
			- 순서: 이름이 검색어와 같은 역 → 검색어로 시작하는 역 → 검색어가 들어간 역. 같은 순위에서는 짧은 이름부터.
			  초성이나 입력 중인 글자로 찾아도 같은 기준입니다.
			- 최대 20건. 검색어가 없거나 비어 있으면 빈 목록입니다.
			""")
	@GetMapping
	public ApiResponse<List<StationSearchResponse>> search(
		@Parameter(description = "검색어 (역 이름 일부)", example = "강남역")
		@RequestParam(defaultValue = "") String query) {
		return ApiResponse.ok(stationService.search(query));
	}
}
