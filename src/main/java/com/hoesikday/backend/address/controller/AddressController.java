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
			- 도로명, 건물명, 지번으로 검색, 토큰 불필요
			- 한 페이지 10건, `hasNext`가 true면 `page`를 늘려 다음 결과 조회
			- 검색어가 2자 미만이면 빈 결과
			- 검색어가 너무 넓거나(예: "서울") 숫자뿐이거나 특수문자가 있으면 결과 없이 `guide`에 안내 문구 반환, 화면에 그대로 표시
			- `addressKey`는 집, 회사 주소 저장 요청에 사용

			**오류**
			- 503 `ADDRESS_503`: 행안부 장애 또는 지연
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
			- 집 주소를 저장하기 전 가까운 역 표시용, 토큰 불필요
			- 검색 결과마다 호출하지 말고 **고른 주소 하나**의 `addressKey`로만 호출
			- 기준은 내 정보의 `homeNearestStation`과 동일, 10km 안에 역이 없으면 `station`은 null

			**오류**
			- 400 `ADDRESS_400_2`: 좌표가 없는 주소
			- 400 `ADDRESS_400_3`: `addressKey`가 없거나 형식이 틀림
			- 503 `ADDRESS_503_2`: 좌표 조회 실패
			""")
	@GetMapping("/nearest-station")
	public ApiResponse<NearestStationResponse> nearestStation(
		@Parameter(description = "주소 검색 결과의 주소 식별값", example = "1168010100-116803122010-0-152-0")
		@RequestParam(defaultValue = "") String addressKey) {
		return ApiResponse.ok(addressService.nearestStation(addressKey));
	}
}
