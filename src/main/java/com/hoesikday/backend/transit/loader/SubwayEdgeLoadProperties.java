package com.hoesikday.backend.transit.loader;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * load-subway-edges profile 전용. dataDir은 KRIC 시각표 저장 폴더, refresh가 true면 파일이 있어도 다시 요청.
 * KRIC 환승정보에 거리·시간이 없어 모든 환승에 transferMinutes를 동일하게 적용
 */
@Validated
@ConfigurationProperties("subway.load")
public record SubwayEdgeLoadProperties(
	@NotBlank String dataDir,
	boolean refresh,
	@NotNull @Positive BigDecimal transferMinutes
) {
}
