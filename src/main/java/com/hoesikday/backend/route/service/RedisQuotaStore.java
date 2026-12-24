package com.hoesikday.backend.route.service;

import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/** 모든 서버가 사용량을 공유하도록 Redis에 저장 */
@Component
@RequiredArgsConstructor
class RedisQuotaStore implements QuotaStore {

	/** 조회와 증가를 따로 하면 그 사이 다른 서버가 끼어들어 상한을 넘을 수 있어 Lua 스크립트로 한 번에 실행 */
	private static final RedisScript<Long> ADD_WITHIN_LIMIT = RedisScript.of("""
		local used = tonumber(redis.call('GET', KEYS[1]) or '0')
		if used + tonumber(ARGV[1]) > tonumber(ARGV[2]) then
			return 0
		end
		redis.call('INCRBY', KEYS[1], ARGV[1])
		redis.call('EXPIRE', KEYS[1], ARGV[3])
		return 1
		""", Long.class);

	private final StringRedisTemplate redisTemplate;

	@Override
	public boolean addWithinLimit(String key, int count, int limit, Duration timeToLive) {
		Long added = redisTemplate.execute(ADD_WITHIN_LIMIT, List.of(key), String.valueOf(count),
			String.valueOf(limit), String.valueOf(timeToLive.toSeconds()));
		return Long.valueOf(1).equals(added);
	}

	@Override
	public int get(String key) {
		String used = redisTemplate.opsForValue().get(key);
		return used == null ? 0 : Integer.parseInt(used);
	}
}
