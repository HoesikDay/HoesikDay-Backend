package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

@Schema(description = "날짜 후보 추가 요청")
public record AddDateOptionRequest(
	@Schema(description = "후보 날짜 (yyyy-MM-dd). 오늘(한국 날짜)부터 추가할 수 있다", example = "2026-12-18")
	@NotNull(message = "날짜를 보내세요.")
	LocalDate date
) {
}
