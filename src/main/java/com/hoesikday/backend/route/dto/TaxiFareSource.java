package com.hoesikday.backend.route.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "택시비 계산 방법. KAKAO: 카카오모빌리티 요금(실제 도로·회식이 끝나는 시각의 막힘) + 심야 할증, "
	+ "ESTIMATE: 직선거리로 어림한 요금 + 심야 할증 (화면에 \"추정\" 표시)")
public enum TaxiFareSource {
	KAKAO,
	ESTIMATE
}
