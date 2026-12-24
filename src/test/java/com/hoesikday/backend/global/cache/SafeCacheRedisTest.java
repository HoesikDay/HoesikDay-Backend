package com.hoesikday.backend.global.cache;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.route.dto.RouteFareResponse;
import com.hoesikday.backend.route.dto.RouteLegKind;
import com.hoesikday.backend.route.dto.RouteLegResponse;
import com.hoesikday.backend.route.dto.RouteResponse;
import com.hoesikday.backend.route.dto.RouteType;
import com.hoesikday.backend.route.service.CachedRoutes;
import com.hoesikday.backend.route.service.CachedTravelTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.cache.CacheStatistics;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 실제 Redis에 저장되는 형식과 여러 건 조회 확인 */
@SpringBootTest(properties = "spring.cache.type=redis")
@Import(TestcontainersConfiguration.class)
class SafeCacheRedisTest {

	private static final Instant FETCHED_AT = Instant.parse("2026-12-18T09:00:00Z");

	@Autowired
	private SafeCaches caches;

	@Autowired
	private CacheManager cacheManager;

	@Autowired
	private StringRedisTemplate redisTemplate;

	@BeforeEach
	void setUp() {
		cacheManager.getCache(CacheConfig.TRANSIT_ROUTE).clear();
		cacheManager.getCache(CacheConfig.TRAVEL_TIME).clear();
	}

	@Test
	void 경로를_저장했다_꺼내면_그대로다() {
		SafeCache<CachedRoutes> cache = caches.get(CacheConfig.TRANSIT_ROUTE, CachedRoutes.class);
		CachedRoutes routes = new CachedRoutes(List.of(new RouteResponse(RouteType.SUBWAY, 19, 11_141, 0,
			new RouteFareResponse(1650, 1650), List.of(new RouteLegResponse(RouteLegKind.SUBWAY, 19, 11_141, "2호선", "일반",
				0, "역삼", "강남", 1)))), FETCHED_AT);

		cache.put("a", routes);

		assertThat(cache.get("a")).hasValue(routes);
	}

	@Test
	void 클래스_이름_없는_JSON으로_하루_동안_저장한다() {
		caches.get(CacheConfig.TRAVEL_TIME, CachedTravelTime.class).put("a", new CachedTravelTime(10, FETCHED_AT));

		assertThat(redisTemplate.opsForValue().get("hoesikday:travel-time::a"))
			.contains("\"minutes\":10").doesNotContain("com.hoesikday");
		assertThat(redisTemplate.getExpire("hoesikday:travel-time::a"))
			.isBetween(Duration.ofHours(23).toSeconds(), Duration.ofDays(1).toSeconds());
	}

	@Test
	void 여러_건을_한_번에_읽고_적중률에도_더한다() {
		SafeCache<CachedTravelTime> cache = caches.get(CacheConfig.TRAVEL_TIME, CachedTravelTime.class);
		cache.put("a", new CachedTravelTime(10, FETCHED_AT));
		cache.put("b", new CachedTravelTime(null, FETCHED_AT));
		RedisCache redisCache = (RedisCache) cacheManager.getCache(CacheConfig.TRAVEL_TIME);
		CacheStatistics before = redisCache.getStatistics();

		assertThat(cache.getAll(List.of("a", "b", "c")))
			.containsOnlyKeys("a", "b")
			.containsEntry("a", new CachedTravelTime(10, FETCHED_AT))
			.containsEntry("b", new CachedTravelTime(null, FETCHED_AT));

		CacheStatistics after = redisCache.getStatistics();
		assertThat(after.getHits() - before.getHits()).isEqualTo(2);
		assertThat(after.getMisses() - before.getMisses()).isEqualTo(1);
	}

	@Test
	void 형식이_달라진_옛_값은_없는_것으로_본다() {
		redisTemplate.opsForValue().set("hoesikday:travel-time::a", "{깨진 값");
		SafeCache<CachedTravelTime> cache = caches.get(CacheConfig.TRAVEL_TIME, CachedTravelTime.class);

		assertThat(cache.get("a")).isEmpty();
		assertThat(cache.getAll(List.of("a"))).isEmpty();
	}
}
