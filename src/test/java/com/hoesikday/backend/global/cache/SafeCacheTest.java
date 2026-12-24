package com.hoesikday.backend.global.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.data.redis.RedisConnectionFailureException;

class SafeCacheTest {

	private final SafeCache<Integer> cache =
		SafeCaches.of(new ConcurrentMapCacheManager("test")).get("test", Integer.class);

	@Test
	void Redis가_꺼져_있으면_읽기는_빈_값이고_쓰기는_무시한다() {
		SafeCache<Integer> down = downCache();

		assertThat(down.get("a")).isEmpty();
		assertThat(down.getAll(List.of("a", "b"))).isEmpty();
		down.put("a", 1);
		assertThat(down.getOrLoad("a", () -> 7)).isEqualTo(7);
	}

	@Test
	void 만들다_난_예외는_그대로_전달하고_저장하지_않는다() {
		assertThatThrownBy(() -> cache.getOrLoad("a", () -> {
			throw new IllegalStateException("실패");
		})).isInstanceOf(IllegalStateException.class).hasMessage("실패");

		assertThat(cache.getOrLoad("a", () -> 7)).isEqualTo(7);
	}

	@Test
	void 쓸_수_없는_값이면_새로_만들어_덮어쓴다() {
		cache.put("a", 1);

		assertThat(cache.getOrLoad("a", value -> value > 5, () -> 7)).isEqualTo(7);
		assertThat(cache.get("a")).hasValue(7);
	}

	@Test
	void 여러_건을_찾으면_있는_것만_준다() {
		cache.put("a", 1);

		assertThat(cache.getAll(List.of("a", "b"))).containsOnlyKeys("a").containsEntry("a", 1);
	}

	@Test
	void 같은_키를_동시에_요청해도_한_번만_만든다() throws Exception {
		AtomicInteger loads = new AtomicInteger();
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(5)) {
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < 5; i++) {
				results.add(executor.submit(() -> cache.getOrLoad("a", () -> {
					started.countDown();
					await(release);
					return loads.incrementAndGet();
				})));
			}
			started.await();
			release.countDown();
			for (Future<Integer> result : results) {
				assertThat(result.get()).isEqualTo(1);
			}
		}
		assertThat(loads).hasValue(1);
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static SafeCache<Integer> downCache() {
		RedisConnectionFailureException failure = new RedisConnectionFailureException("연결 실패");
		Cache cache = mock(Cache.class);
		given(cache.getName()).willReturn("test");
		given(cache.get(any(), any(Class.class))).willThrow(failure);
		willThrow(failure).given(cache).put(any(), any());
		return new SafeCache<>(cache, Integer.class, null);
	}
}
