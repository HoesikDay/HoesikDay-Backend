package com.hoesikday.backend.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** @Scheduled 작업(공휴일 매일 갱신 등) 활성화 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
