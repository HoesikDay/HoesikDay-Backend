package com.hoesikday.backend.transit.controller;

import com.hoesikday.backend.global.response.ApiResponse;
import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.service.StationService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/stations")
public class StationController {

	private final StationService stationService;

	/**
	 * 역 이름 검색 (집 근처역 선택 등). 로그인 없이 쓸 수 있다.
	 * query가 없거나 비어 있으면 빈 목록을 돌려준다.
	 */
	@GetMapping
	public ApiResponse<List<StationSearchResponse>> search(@RequestParam(defaultValue = "") String query) {
		return ApiResponse.ok(stationService.search(query));
	}
}
