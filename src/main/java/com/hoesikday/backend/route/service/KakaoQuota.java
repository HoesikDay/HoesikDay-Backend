package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.config.KakaoDailyLimitProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 카카오 API의 기능별 하루 호출 수 (한국 날짜 기준). Redis에 저장해 모든 서버의 합계로 계산.
 * 이동 시간이 카카오맵 무료 한도(하루 1,000건)를 다 써서 가는 길까지 막히지 않도록 기능마다 상한을 구분.
 * 카카오맵은 한도를 넘으면 400으로 막히지만, 카카오모빌리티는 과금 여부가 문서에 없어 무료량보다 낮게 설정.
 * 사용량을 확인할 수 없으면 한도를 넘을 수 있으므로 호출을 막음
 */
@Slf4j
@Component
public class KakaoQuota {

	public enum Use {
		/** 장소 탭 이동 시간 */
		TRAVEL_TIME,
		/** 확정 탭 가는 길 */
		ROUTE,
		/** 확정 탭 택시비 (카카오모빌리티, 별도 한도) */
		TAXI_FARE
	}

	/** 날짜가 키에 있어 다음 날이면 새로 계산, 지난 기록은 이 기간 뒤 삭제 */
	private static final Duration KEEP = Duration.ofDays(2);

	private final QuotaStore store;
	private final Clock clock;
	private final Map<Use, Integer> limits = new EnumMap<>(Use.class);
	/** 이 서버에서 한도 초과를 기록한 날짜 */
	private final Map<Use, LocalDate> warnedOn = new ConcurrentHashMap<>();
	private final AtomicBoolean storeFailing = new AtomicBoolean();

	public KakaoQuota(KakaoDailyLimitProperties properties, QuotaStore store, Clock clock) {
		this.store = store;
		this.clock = clock;
		limits.put(Use.TRAVEL_TIME, properties.travelTime());
		limits.put(Use.ROUTE, properties.route());
		limits.put(Use.TAXI_FARE, properties.taxiFare());
	}

	/** 일부만 호출하면 추정으로 표시해 한도만 쓰게 되므로, count건을 모두 확보할 수 없으면 false */
	public boolean tryAcquire(Use use, int count) {
		if (count <= 0) {
			return true;
		}
		LocalDate today = LocalDate.now(clock);
		try {
			boolean acquired = store.addWithinLimit(key(use, today), count, limit(use), KEEP);
			storeRecovered();
			// 한도를 넘은 뒤에는 요청마다 실행되므로 하루에 한 번만 기록
			if (!acquired && !today.equals(warnedOn.put(use, today))) {
				log.warn("카카오 API 오늘 한도에 닿았습니다: {} 상한 {}건", use, limit(use));
			}
			return acquired;
		} catch (RuntimeException e) {
			storeFailed(e);
			return false;
		}
	}

	/** 오늘 모든 서버가 사용한 건수, 확인할 수 없으면 빈 값 */
	public OptionalInt used(Use use) {
		try {
			int used = store.get(key(use, LocalDate.now(clock)));
			storeRecovered();
			return OptionalInt.of(used);
		} catch (RuntimeException e) {
			storeFailed(e);
			return OptionalInt.empty();
		}
	}

	public int limit(Use use) {
		return limits.get(use);
	}

	private static String key(Use use, LocalDate day) {
		return "hoesikday:kakao-quota:" + day + ":" + use;
	}

	/** 장애 중에는 요청마다 실패하므로 처음 한 번만 기록 */
	private void storeFailed(RuntimeException e) {
		if (storeFailing.compareAndSet(false, true)) {
			log.warn("카카오 사용량을 확인할 수 없어 카카오를 호출하지 않습니다: {}", e.getClass().getSimpleName());
		}
	}

	private void storeRecovered() {
		if (storeFailing.get() && storeFailing.compareAndSet(true, false)) {
			log.info("카카오 사용량을 다시 확인할 수 있습니다.");
		}
	}
}
