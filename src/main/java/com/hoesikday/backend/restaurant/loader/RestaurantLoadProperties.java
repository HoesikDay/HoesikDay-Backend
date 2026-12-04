package com.hoesikday.backend.restaurant.loader;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 음식점 적재 설정 (load-restaurants profile에서만 사용)
 *
 * @param csvPath       정제 CSV 경로 (scripts/restaurants/normalize.py 결과)
 * @param maxCloseRatio 한 번에 폐업 처리할 수 있는 최대 비율 (영업 중 가게 대비, 0~1).
 *                      잘린 파일이나 다른 지역 파일을 넣어 대부분의 가게가 폐업 처리되는 사고를 막는다.
 *                      넘으면 적재 전체를 롤백한다. 의도한 대량 폐업이면 실행할 때 값을 올린다.
 */
@Validated
@ConfigurationProperties("restaurant.load")
public record RestaurantLoadProperties(
	@NotBlank String csvPath,
	@DefaultValue("0.1") @DecimalMin("0") @DecimalMax("1") double maxCloseRatio
) {
}
