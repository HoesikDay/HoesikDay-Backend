package com.hoesikday.backend.address.controller;

import com.hoesikday.backend.address.dto.AddressSearchResponse;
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

@Tag(name = "주소", description = "행정안전부 도로명주소 검색")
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
}
