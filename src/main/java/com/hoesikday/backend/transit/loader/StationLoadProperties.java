package com.hoesikday.backend.transit.loader;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** load-stations profile 전용. csvPath는 scripts/stations/normalize.py 결과 파일 */
@Validated
@ConfigurationProperties("station.load")
public record StationLoadProperties(@NotBlank String csvPath) {
}
