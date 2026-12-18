package com.hoesikday.backend.route.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 대중교통 경로 조회의 기능별 하루 상한 (무료 1,000건을 나눠 쓴다).
 *
 * @param travelTime 장소 탭 이동 시간
 * @param route 확정 탭 가는 길
 */
@ConfigurationProperties("kakao-map.daily-limit")
public record KakaoTransitLimitProperties(int travelTime, int route) {
}
