package com.hoesikday.backend.route.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 카카오 API의 기능별 하루 상한. travelTime과 route는 카카오맵 무료 1,000건을 나눠 쓰고, taxiFare는 별도 (무료 5,000건) */
@ConfigurationProperties("kakao-map.daily-limit")
public record KakaoDailyLimitProperties(int travelTime, int route, int taxiFare) {
}
