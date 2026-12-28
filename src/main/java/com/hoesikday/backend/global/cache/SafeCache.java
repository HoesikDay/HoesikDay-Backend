package com.hoesikday.backend.global.cache;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;

/**
 * Redis 장애가 API 오류로 이어지지 않도록 감싼 캐시. 읽기 실패는 캐시 없음으로, 쓰기 실패는 무시.
 * 캐시 키에 집 좌표가 있어 로그에는 캐시 이름과 예외 종류만 기록
 */
@Slf4j
public final class SafeCache<T> {

	private final Cache cache;
	private final Class<T> type;
	/** Redis가 아니면 null */
	private final RedisMultiGet multiGet;
	/** 이 서버에서 값을 만드는 중인 키 */
	private final Map<String, CompletableFuture<T>> loading = new ConcurrentHashMap<>();
	private final AtomicBoolean failing = new AtomicBoolean();

	SafeCache(Cache cache, Class<T> type, RedisMultiGet multiGet) {
		this.cache = cache;
		this.type = type;
		this.multiGet = multiGet;
	}

	public Optional<T> get(String key) {
		try {
			T value = cache.get(key, type);
			recovered();
			return Optional.ofNullable(value);
		} catch (RuntimeException e) {
			failed(e);
			return Optional.empty();
		}
	}

	/** 건수만큼 Redis를 왕복하지 않도록 한 번에 조회. 없는 키는 결과에서 제외 */
	public Map<String, T> getAll(List<String> keys) {
		Map<String, T> found = new HashMap<>();
		if (keys.isEmpty()) {
			return found;
		}
		if (multiGet == null) {
			keys.forEach(key -> get(key).ifPresent(value -> found.put(key, value)));
			return found;
		}
		try {
			multiGet.read(keys).forEach((key, value) -> found.put(key, type.cast(value)));
			recovered();
			return found;
		} catch (RuntimeException e) {
			failed(e);
			return Map.of();
		}
	}

	public void put(String key, T value) {
		try {
			cache.put(key, value);
		} catch (RuntimeException e) {
			failed(e);
		}
	}

	public T getOrLoad(String key, Supplier<T> loader) {
		return getOrLoad(key, value -> true, loader);
	}

	/**
	 * usable을 만족하는 값이 없으면 loader로 만들어 저장. loader의 예외는 그대로 전달하고 저장하지 않음.
	 * 같은 서버의 동시 요청은 한 번만 만들고 결과를 공유
	 */
	public T getOrLoad(String key, Predicate<T> usable, Supplier<T> loader) {
		CompletableFuture<T> mine = new CompletableFuture<>();
		CompletableFuture<T> running = loading.putIfAbsent(key, mine);
		if (running != null) {
			return join(running);
		}
		try {
			T value = get(key).filter(usable).orElseGet(() -> {
				T loaded = loader.get();
				put(key, loaded);
				return loaded;
			});
			mine.complete(value);
			return value;
		} catch (RuntimeException | Error e) {
			mine.completeExceptionally(e);
			throw e;
		} finally {
			loading.remove(key, mine);
		}
	}

	private static <T> T join(CompletableFuture<T> running) {
		try {
			return running.join();
		} catch (CompletionException e) {
			if (e.getCause() instanceof RuntimeException cause) {
				throw cause;
			}
			throw e;
		}
	}

	/** 장애 중에는 요청마다 실패하므로 처음 한 번만 기록 */
	private void failed(Exception e) {
		if (failing.compareAndSet(false, true)) {
			Throwable cause = e.getCause() == null ? e : e.getCause();
			log.warn("{} 캐시를 쓸 수 없어 캐시 없이 처리합니다: {}", cache.getName(), cause.getClass().getSimpleName());
		}
	}

	private void recovered() {
		if (failing.get() && failing.compareAndSet(true, false)) {
			log.info("{} 캐시가 다시 동작합니다.", cache.getName());
		}
	}
}
