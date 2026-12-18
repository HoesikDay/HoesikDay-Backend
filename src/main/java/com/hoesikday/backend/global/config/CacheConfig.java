package com.hoesikday.backend.global.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.cache.autoconfigure.CacheManagerCustomizer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 캐시 켜기. 캐시 종류·크기·만료는 application.yaml에 둔다
 * (지금은 Caffeine, 서버가 여러 대가 되면 Redis로 설정만 바꾼다).
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig {

	/** 주소 식별값(addressKey) → 위도·경도 */
	public static final String ADDRESS_COORD = "address-coord";

	/** 출발·도착 좌표 → 카카오 대중교통 경로 (확정 탭 가는 길, 장소 탭 이동 시간) */
	public static final String TRANSIT_ROUTE = "transit-route";

	/** 확정 장소·내 집 좌표·출발 시각 → 카카오모빌리티 택시 요금 (확정 탭 택시비) */
	public static final String TAXI_FARE = "taxi-fare";

	/**
	 * 대중교통 캐시는 좌표 캐시와 크기가 달라 따로 등록한다. spring.cache.caffeine.spec은 모든 캐시에 같은 값이 들어간다.
	 * Caffeine을 쓸 때만 적용된다: 캐시를 끈 테스트(type: none)나 나중에 Redis로 바꾸면 이 설정은 쓰이지 않는다.
	 */
	@Bean
	CacheManagerCustomizer<CaffeineCacheManager> transitRouteCacheCustomizer(
		@Value("${hoesikday.cache.transit-route-spec}") String spec) {
		return manager -> manager.registerCustomCache(TRANSIT_ROUTE, Caffeine.from(spec).build());
	}
}
