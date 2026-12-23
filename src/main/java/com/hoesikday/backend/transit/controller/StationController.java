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
			- 집 근처역 선택용, 토큰 불필요
			- 같은 이름, 같은 지역의 역은 한 건으로 묶음 (강남 = 2호선 + 신분당선), 지역이 다르면 별도 (양평: 서울, 경기)
			- 초성(`ㄱㄴ` → 강남)과 입력 중인 글자(`강ㄴ` → 강남)로도 검색, 초성 한 글자는 그 초성으로 시작하는 역만 검색
			- 공백과 끝의 "역"은 무시 ("강남 역" → "강남")
			- 순서: 검색어와 같은 역 → 검색어로 시작 → 검색어 포함, 같은 순위는 짧은 이름부터
			- 최대 20건, 검색어가 비어 있으면 빈 목록
			""")
	@GetMapping
	public ApiResponse<List<StationSearchResponse>> search(
		@Parameter(description = "검색어 (역 이름 일부)", example = "강남역")
		@RequestParam(defaultValue = "") String query) {
		return ApiResponse.ok(stationService.search(query));
	}
}
