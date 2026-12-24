package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.config.KakaoDailyLimitProperties;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 카카오 API의 기능별 하루 호출 수 (한국 날짜 기준).
 * 이동 시간이 카카오맵 무료 한도(하루 1,000건)를 다 써서 가는 길까지 막히지 않도록 기능마다 상한을 구분.
 * 카카오맵은 한도를 넘으면 400으로 막히지만, 카카오모빌리티는 과금 여부가 문서에 없어 무료량보다 낮게 설정.
 * 서버 메모리에만 저장하므로 재시작하면 0부터 다시 계산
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

	private final Clock clock;
	private final Map<Use, Integer> limits = new EnumMap<>(Use.class);
	private final Map<Use, Integer> used = new EnumMap<>(Use.class);
	private final Map<Use, Boolean> warned = new EnumMap<>(Use.class);
	private LocalDate day;

	public KakaoQuota(KakaoDailyLimitProperties properties, Clock clock) {
		this.clock = clock;
		limits.put(Use.TRAVEL_TIME, properties.travelTime());
		limits.put(Use.ROUTE, properties.route());
		limits.put(Use.TAXI_FARE, properties.taxiFare());
	}

	/** 일부만 호출하면 추정으로 표시해 한도만 쓰게 되므로, count건을 모두 확보할 수 없으면 false */
	public synchronized boolean tryAcquire(Use use, int count) {
		if (count <= 0) {
			return true;
		}
		resetIfNewDay();
		int next = used.getOrDefault(use, 0) + count;
		if (next > limits.get(use)) {
			if (!warned.getOrDefault(use, false)) {
				// 한도를 넘은 뒤에는 요청마다 실행되므로 하루에 한 번만 기록
				log.warn("카카오 API 오늘 한도에 닿았습니다: {} {}건 사용, 상한 {}건", use, used.getOrDefault(use, 0),
					limits.get(use));
				warned.put(use, true);
			}
			return false;
		}
		used.put(use, next);
		return true;
	}

	/** 오늘 사용한 건수 */
	public synchronized int used(Use use) {
		resetIfNewDay();
		return used.getOrDefault(use, 0);
	}

	public int limit(Use use) {
		return limits.get(use);
	}

	private void resetIfNewDay() {
		LocalDate today = LocalDate.now(clock);
		if (!today.equals(day)) {
			day = today;
			used.clear();
			warned.clear();
		}
	}
}
