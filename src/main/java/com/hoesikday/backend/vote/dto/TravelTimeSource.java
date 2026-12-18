package com.hoesikday.backend.vote.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 장소 탭 이동 시간을 어떻게 계산했는지 */
@Schema(description = """
	이동 시간 출처.
	KAKAO: 카카오 대중교통 길찾기의 가장 빠른 경로 (걷기·버스 포함, 기다리는 시간 제외).
	ESTIMATE: 우리 추정 (역 사이 지하철 시간만, 걷기·기다리는 시간 제외라 실제보다 짧다). 후보끼리 비교하는 용도로만 쓴다""")
public enum TravelTimeSource {
	KAKAO,
	ESTIMATE
}
