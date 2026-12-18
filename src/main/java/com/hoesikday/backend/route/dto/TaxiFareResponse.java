package com.hoesikday.backend.route.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "확정 장소 → 내 집 택시비 (회식이 끝나는 시각에 탈 때)")
public record TaxiFareResponse(

	@Schema(description = "예상 요금 (원, 서울 중형택시, 심야 할증 포함, 100원 단위)", example = "26000")
	int fare,

	@Schema(description = "계산 방법", example = "KAKAO")
	TaxiFareSource source
) {
}
