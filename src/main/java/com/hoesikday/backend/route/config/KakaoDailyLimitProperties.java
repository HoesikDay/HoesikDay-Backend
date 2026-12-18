package com.hoesikday.backend.route.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 API의 기능별 하루 상한.
 *
 * @param travelTime 장소 탭 이동 시간 (카카오맵 대중교통, 가는 길과 무료 하루 1,000건을 나눠 쓴다)
 * @param route      확정 탭 가는 길 (카카오맵 대중교통)
 * @param taxiFare   확정 탭 택시비 (카카오모빌리티 미래 운행 정보 길찾기, 무료 하루 5,000건)
 */
@ConfigurationProperties("kakao-map.daily-limit")
public record KakaoDailyLimitProperties(int travelTime, int route, int taxiFare) {
}
