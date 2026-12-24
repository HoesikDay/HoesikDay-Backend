package com.hoesikday.backend.global.config;

import com.hoesikday.backend.address.service.CachedLocation;
import com.hoesikday.backend.route.service.CachedRoutes;
import com.hoesikday.backend.route.service.CachedTravelTime;
import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.CacheStatisticsCollector;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager.RedisCacheManagerBuilder;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.json.JsonMapper;

/** 캐시 이름과 만료는 application.yaml에서 설정. 서버를 재시작하거나 여러 대로 늘려도 유지되도록 Redis 사용 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig {

	/** 주소 식별값(addressKey) → 위도·경도 */
	public static final String ADDRESS_COORD = "address-coord";

	/** 출발·도착 좌표 → 카카오 대중교통 경로 (가는 길) */
	public static final String TRANSIT_ROUTE = "transit-route";

	/** 출발·도착 좌표 → 카카오 대중교통 소요 시간 (장소 탭 이동 시간) */
	public static final String TRAVEL_TIME = "travel-time";

	/** 확정 장소·내 집 좌표·출발 시각 → 카카오모빌리티 택시 요금 */
	public static final String TAXI_FARE = "taxi-fare";

	/** 캐시마다 값 타입을 지정해 JSON에 클래스 이름이 들어가지 않도록 설정 */
	@Bean
	RedisCacheManagerBuilderCustomizer jsonCacheCustomizer(JsonMapper jsonMapper,
		RedisConnectionFactory connectionFactory, CacheStatisticsCollector statistics) {
		return builder -> {
			// 기본값은 저장 결과를 기다리지 않아 실패해도 알 수 없으므로 immediateWrites 사용
			builder.cacheWriter(RedisCacheWriter.create(connectionFactory,
				writer -> writer.collectStatistics(statistics).immediateWrites()));
			json(builder, ADDRESS_COORD, CachedLocation.class, jsonMapper);
			json(builder, TRANSIT_ROUTE, CachedRoutes.class, jsonMapper);
			json(builder, TRAVEL_TIME, CachedTravelTime.class, jsonMapper);
			json(builder, TAXI_FARE, Integer.class, jsonMapper);
		};
	}

	/** 적중률 지표용. 여러 건 조회(RedisMultiGet)도 같은 통계에 더하도록 빈으로 등록 */
	@Bean
	CacheStatisticsCollector cacheStatistics() {
		return CacheStatisticsCollector.create();
	}

	/** 연결이 끊긴 동안 명령을 쌓아 두고 기다리지 않고 바로 실패 처리 */
	@Bean
	LettuceClientOptionsBuilderCustomizer rejectWhenDisconnected() {
		return options -> options.disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS);
	}

	private static void json(RedisCacheManagerBuilder builder, String name, Class<?> type, JsonMapper jsonMapper) {
		RedisCacheConfiguration defaults = builder.getCacheConfigurationFor(name).orElseThrow();
		builder.withCacheConfiguration(name, defaults.disableCachingNullValues()
			.serializeValuesWith(SerializationPair.fromSerializer(new JacksonJsonRedisSerializer<>(jsonMapper, type))));
	}
}
