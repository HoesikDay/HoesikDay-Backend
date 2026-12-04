package com.hoesikday.backend.address.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "주소 검색 결과")
public record AddressSearchResponse(
	@Schema(description = "전체 결과 수", example = "1")
	int totalCount,

	@Schema(description = "현재 페이지 (1부터)", example = "1")
	int page,

	@Schema(description = "다음 페이지가 있는지", example = "false")
	boolean hasNext,

	@Schema(description = "이번 페이지의 주소")
	List<AddressResponse> addresses,

	@Schema(description = "검색어를 고쳐야 할 때의 안내 (예: 너무 넓은 검색어). 정상이면 null",
		example = "주소를 상세히 입력해 주시기 바랍니다.", nullable = true)
	String guide
) {

	public static AddressSearchResponse empty(int page) {
		return new AddressSearchResponse(0, page, false, List.of(), null);
	}
}
