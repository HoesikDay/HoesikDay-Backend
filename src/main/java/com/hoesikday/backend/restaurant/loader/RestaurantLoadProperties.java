package com.hoesikday.backend.restaurant.loader;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * load-restaurants profile 전용. csvPath는 scripts/restaurants/normalize.py 결과 파일.
 * maxCloseRatio(0~1)는 잘린 파일로 가게가 대량 폐업 처리되는 사고 방지용, 넘으면 전체 롤백.
 * 의도한 대량 폐업이면 실행할 때 값을 올려서 적재
 */
@Validated
@ConfigurationProperties("restaurant.load")
public record RestaurantLoadProperties(
	@NotBlank String csvPath,
	@DefaultValue("0.1") @DecimalMin("0") @DecimalMax("1") double maxCloseRatio
) {
}
