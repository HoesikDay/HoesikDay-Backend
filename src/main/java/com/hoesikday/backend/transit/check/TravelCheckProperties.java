package com.hoesikday.backend.transit.check;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 이동 시간 검증 설정 (travel-check profile에서만 사용).
 * <p>
 * 추정 계산 값(도보 속도·우회 비율·대기)과 합격 기준은 결과를 보기 전에 정해 두고, 결과를 보고 바꾸지 않는다.
 * 같은 경로로 맞춘 값은 그 경로에서만 좋아 보이기 때문이다.
 *
 * @param roomsFile           검증할 가상 회식방(회사·후보 가게·집) 파일. 저장소에 올려 같은 경로로 다시 잴 수 있게 한다
 * @param outputDir           결과를 쓰는 폴더 (카카오 응답이 들어 있어 git에 올리지 않는다)
 * @param generate            true면 카카오를 부르지 않고 DB에서 방을 새로 골라 roomsFile에 쓴다
 * @param seed                방을 고를 때 쓰는 값. 같은 DB·같은 값이면 같은 방이 나온다
 * @param walkMetersPerMinute 걷는 속도 (m/분)
 * @param walkDetour          직선거리에 곱하는 우회 비율 (실제 길은 직선보다 길다)
 * @param waitMinutes         그래프 계산에 더하는 열차 대기 시간 (분). 시각표 계산은 실제 시각으로 기다린다
 * @param windowMinutes       시각표 계산에서 역에 닿는 시각을 1분씩 옮겨 가며 평균을 낼 범위 (분)
 * @param toleranceMinutes    합격 기준: 카카오와 이 시간 안이면 맞았다고 본다 (분)
 * @param passRatio           합격 기준: 맞은 경로의 비율
 * @param orderTieMinutes     순서 비교: 카카오 기준 차이가 이 시간 이하인 두 후보는 비슷하다고 보고 세지 않는다 (분)
 * @param orderPassRatio      합격 기준: 같은 방 후보끼리 빠른 순서가 카카오와 같은 비율
 * @param kakaoDelayMillis    카카오 호출 사이 쉬는 시간 (한꺼번에 몰아 부르지 않게)
 */
@Validated
@ConfigurationProperties("travel-check")
public record TravelCheckProperties(
	@NotBlank String roomsFile,
	@NotBlank String outputDir,
	boolean generate,
	@NotBlank String seed,
	@Positive double walkMetersPerMinute,
	@Positive double walkDetour,
	@PositiveOrZero double waitMinutes,
	@Positive int windowMinutes,
	@Positive double toleranceMinutes,
	@Positive double passRatio,
	@PositiveOrZero double orderTieMinutes,
	@Positive double orderPassRatio,
	@PositiveOrZero long kakaoDelayMillis
) {
}
