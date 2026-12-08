package com.hoesikday.backend.address.controller;

import com.hoesikday.backend.address.dto.AddressSearchResponse;
import com.hoesikday.backend.address.dto.NearestStationResponse;
import com.hoesikday.backend.address.service.AddressService;
import com.hoesikday.backend.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "주소", description = "행정안전부 도로명주소 검색, 고른 주소의 가까운 역 미리보기")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/addresses")
public class AddressController {

	private final AddressService addressService;

	@Operation(
		summary = "주소 검색",
		description = """
			도로명·건물명·지번으로 주소를 찾습니다. 집·회사 주소 입력에 씁니다. 로그인 없이 호출할 수 있습니다.

			- 한 페이지 10건. `hasNext`가 true면 `page`를 늘려 다음 결과를 받습니다.
			- 검색어가 2자 미만이면 빈 결과입니다 (행안부를 부르지 않음).
			- 검색어가 너무 넓거나(예: "서울") 숫자만, 특수문자가 있으면 결과 없이 `guide`에 안내 문구가 옵니다.
			  화면에 그대로 보여주면 됩니다.
			- 결과의 `addressKey`를 집·회사 주소 저장 요청에 보냅니다.
			- 행안부 장애·지연 시 503 `ADDRESS_503`입니다.
			""")
	@GetMapping
	public ApiResponse<AddressSearchResponse> search(
		@Parameter(description = "검색어", example = "테헤란로 152")
		@RequestParam(defaultValue = "") String query,
		@Parameter(description = "페이지 (1부터)", example = "1")
		@RequestParam(defaultValue = "1") @Min(value = 1, message = "page는 1 이상이어야 합니다.")
		@Max(value = 100, message = "page는 100 이하여야 합니다.") int page) {
		return ApiResponse.ok(addressService.search(query, page));
	}

	@Operation(
		summary = "고른 주소의 가장 가까운 역 (저장 전 미리보기)",
		description = """
			집 주소를 검색해서 고른 직후, 저장하기 전에 가까운 역을 보여 줄 때 씁니다 ("정자동 · 정자역").
			로그인 없이 호출할 수 있습니다 (내 정보를 처음 만드는 사람은 아직 토큰이 없습니다).

			- 주소 검색 결과에서 **고른 주소 하나**의 `addressKey`로 부릅니다. 검색 결과마다 부르지 마세요
			  (부를 때마다 행안부 좌표 API를 한 번 부릅니다).
			- 기준은 내 정보의 `homeNearestStation`과 같습니다: 10km 안의 가장 가까운 역, 같은 이름·지역의 역은 한 묶음.
			- 10km 안에 역이 없으면 `station`이 null입니다 (수도권 밖 주소 등).
			- 저장하지 않습니다. 집 주소 저장은 지금처럼 `roadAddress`와 `addressKey`를 보냅니다.
			- 도보 시간은 주지 않습니다.
			- `addressKey`가 없거나 형식이 틀리면 400 `ADDRESS_400_3`, 좌표가 없는 주소면 400 `ADDRESS_400_2`,
			  행안부 좌표 API 장애면 503 `ADDRESS_503_2`입니다.
			""")
	@GetMapping("/nearest-station")
	public ApiResponse<NearestStationResponse> nearestStation(
		@Parameter(description = "주소 검색 결과의 주소 식별값", example = "1168010100-116803122010-0-152-0")
		@RequestParam(defaultValue = "") String addressKey) {
		return ApiResponse.ok(addressService.nearestStation(addressKey));
	}
}
