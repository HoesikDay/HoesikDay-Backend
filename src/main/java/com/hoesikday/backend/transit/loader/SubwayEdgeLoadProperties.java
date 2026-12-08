package com.hoesikday.backend.transit.loader;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 지하철 구간 적재 설정 (load-subway-edges profile에서만 사용)
 *
 * @param dataDir         KRIC에서 받은 노선·시각표를 저장하는 폴더 (상대 경로는 실행 위치 기준, git에 올리지 않는다)
 * @param refresh         true면 저장된 파일이 있어도 KRIC에서 다시 받는다. false면 없는 노선만 받는다
 * @param transferMinutes 환승 시간 (분). KRIC 환승정보에는 거리·시간이 없어 모든 환승에 같은 값을 쓴다
 */
@Validated
@ConfigurationProperties("subway.load")
public record SubwayEdgeLoadProperties(
	@NotBlank String dataDir,
	boolean refresh,
	@NotNull @Positive BigDecimal transferMinutes
) {
}
