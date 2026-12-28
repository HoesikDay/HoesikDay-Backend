package com.hoesikday.backend.support;

import com.hoesikday.backend.route.service.QuotaStore;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.data.redis.RedisConnectionFailureException;

/** Redis 없이 한도 규칙을 확인하기 위한 저장소 */
public class InMemoryQuotaStore implements QuotaStore {

	private final Map<String, Integer> used = new HashMap<>();
	private boolean down;

	/** Redis 장애 흉내 */
	public void setDown(boolean down) {
		this.down = down;
	}

	@Override
	public synchronized boolean addWithinLimit(String key, int count, int limit, Duration timeToLive) {
		int next = get(key) + count;
		if (next > limit) {
			return false;
		}
		used.put(key, next);
		return true;
	}

	@Override
	public synchronized int get(String key) {
		if (down) {
			throw new RedisConnectionFailureException("연결 실패");
		}
		return used.getOrDefault(key, 0);
	}
}
