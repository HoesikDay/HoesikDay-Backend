package com.hoesikday.backend.global.cache;

import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.CacheStatisticsCollector;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

/** 캐시 이름과 값 타입으로 SafeCache 생성 */
@Component
public class SafeCaches {

	private final CacheManager cacheManager;
	private final RedisConnectionFactory connectionFactory;
	private final CacheStatisticsCollector statistics;

	@Autowired
	SafeCaches(CacheManager cacheManager, ObjectProvider<RedisConnectionFactory> connectionFactory,
		CacheStatisticsCollector statistics) {
		this(cacheManager, connectionFactory.getIfAvailable(), statistics);
	}

	private SafeCaches(CacheManager cacheManager, RedisConnectionFactory connectionFactory,
		CacheStatisticsCollector statistics) {
		this.cacheManager = cacheManager;
		this.connectionFactory = connectionFactory;
		this.statistics = statistics;
	}

	/** Redis 없이 사용 (단위 테스트) */
	public static SafeCaches of(CacheManager cacheManager) {
		return new SafeCaches(cacheManager, (RedisConnectionFactory) null, CacheStatisticsCollector.none());
	}

	public <T> SafeCache<T> get(String name, Class<T> type) {
		Cache cache = Objects.requireNonNull(cacheManager.getCache(name),
			"spring.cache.cache-names에 " + name + "가 없습니다.");
		RedisMultiGet multiGet = cache instanceof RedisCache redisCache
			? new RedisMultiGet(redisCache, connectionFactory, statistics)
			: null;
		return new SafeCache<>(cache, type, multiGet);
	}
}
