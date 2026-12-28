package com.hoesikday.backend.route.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 실제 Redis에서 Lua 스크립트 확인 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RedisQuotaStoreTest {

	private static final String KEY = "test:quota";
	private static final Duration KEEP = Duration.ofDays(2);

	@Autowired
	private StringRedisTemplate redisTemplate;

	private RedisQuotaStore store;

	@BeforeEach
	void setUp() {
		redisTemplate.delete(KEY);
		store = new RedisQuotaStore(redisTemplate);
	}

	@Test
	void 상한까지만_더하고_넘으면_그대로_둔다() {
		assertThat(store.get(KEY)).isZero();
		assertThat(store.addWithinLimit(KEY, 8, 10, KEEP)).isTrue();
		assertThat(store.addWithinLimit(KEY, 3, 10, KEEP)).isFalse();
		assertThat(store.get(KEY)).isEqualTo(8);
		assertThat(store.addWithinLimit(KEY, 2, 10, KEEP)).isTrue();
		assertThat(store.get(KEY)).isEqualTo(10);
	}

	@Test
	void 지난_기록이_쌓이지_않도록_만료_시간을_둔다() {
		store.addWithinLimit(KEY, 1, 10, KEEP);

		assertThat(redisTemplate.getExpire(KEY)).isBetween(KEEP.toSeconds() - 60, KEEP.toSeconds());
	}

	@Test
	void 서버_두_대가_동시에_요청해도_합계가_상한을_넘지_않는다() throws Exception {
		RedisQuotaStore otherServer = new RedisQuotaStore(redisTemplate);
		int succeeded = 0;

		try (ExecutorService executor = Executors.newFixedThreadPool(16)) {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int i = 0; i < 200; i++) {
				RedisQuotaStore server = i % 2 == 0 ? store : otherServer;
				results.add(executor.submit(() -> server.addWithinLimit(KEY, 7, 800, KEEP)));
			}
			for (Future<Boolean> result : results) {
				succeeded += result.get() ? 1 : 0;
			}
		}

		// 7건씩 114번 = 798건, 한 번 더 하면 805건이라 거절
		assertThat(succeeded).isEqualTo(114);
		assertThat(store.get(KEY)).isEqualTo(798);
	}
}
