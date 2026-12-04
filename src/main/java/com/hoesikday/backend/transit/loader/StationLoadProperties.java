package com.hoesikday.backend.transit.loader;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 지하철역 적재 설정 (load-stations profile에서만 사용)
 *
 * @param csvPath 정제 CSV 경로 (scripts/stations/normalize.py 결과)
 */
@Validated
@ConfigurationProperties("station.load")
public record StationLoadProperties(@NotBlank String csvPath) {
}
