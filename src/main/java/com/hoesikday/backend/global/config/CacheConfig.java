package com.hoesikday.backend.global.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * 캐시 켜기. 캐시 종류·크기·만료는 application.yaml의 spring.cache에 둔다
 * (지금은 Caffeine, 서버가 여러 대가 되면 Redis로 설정만 바꾼다).
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig {

	/** 주소 식별값(addressKey) → 위도·경도 */
	public static final String ADDRESS_COORD = "address-coord";
}
