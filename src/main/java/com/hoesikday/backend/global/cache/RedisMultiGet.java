package com.hoesikday.backend.global.cache;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.cache.CacheStatisticsCollector;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

/**
 * 여러 키를 명령 한 번(MGET)으로 조회. Spring Cache에는 여러 건 조회가 없어 직접 구현하고,
 * 키 형식·값 변환·적중률 통계는 같은 이름의 RedisCache와 동일하게 처리
 */
@RequiredArgsConstructor
class RedisMultiGet {

	private final RedisCache cache;
	private final RedisConnectionFactory connectionFactory;
	private final CacheStatisticsCollector statistics;

	/** 없는 키는 결과에서 제외 */
	Map<String, Object> read(List<String> keys) {
		RedisCacheConfiguration configuration = cache.getCacheConfiguration();
		String prefix = configuration.getKeyPrefixFor(cache.getName());
		byte[][] rawKeys = keys.stream()
			.map(key -> toBytes(configuration.getKeySerializationPair().write(prefix + key)))
			.toArray(byte[][]::new);

		List<byte[]> values;
		try (RedisConnection connection = connectionFactory.getConnection()) {
			values = connection.stringCommands().mGet(rawKeys);
		}

		Map<String, Object> found = new HashMap<>();
		for (int i = 0; i < keys.size(); i++) {
			statistics.incGets(cache.getName());
			byte[] value = values.get(i);
			if (value == null) {
				statistics.incMisses(cache.getName());
			} else {
				statistics.incHits(cache.getName());
				found.put(keys.get(i), configuration.getValueSerializationPair().read(ByteBuffer.wrap(value)));
			}
		}
		return found;
	}

	private static byte[] toBytes(ByteBuffer buffer) {
		byte[] bytes = new byte[buffer.remaining()];
		buffer.get(bytes);
		return bytes;
	}
}
