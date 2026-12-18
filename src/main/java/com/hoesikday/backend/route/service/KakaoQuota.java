package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.config.KakaoDailyLimitProperties;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 카카오 API의 하루 호출 수를 기능별로 센다 (한국 날짜가 바뀌면 0부터).
 * <p>
 * 카카오맵 대중교통 무료 한도(하루 1,000건)를 장소 탭 이동 시간과 확정 탭 가는 길이 함께 쓴다. 이동 시간은 후보 × 참석자만큼 불러 한도를 금방 쓰므로,
 * 나눠 두지 않으면 이동 시간이 한도를 다 써서 당일 가는 길까지 막힌다. 그래서 기능마다 상한을 따로 둔다.
 * 택시비(카카오모빌리티)는 무료 하루 5,000건이 따로 있어 대중교통과 나누지 않고 자기 상한만 본다.
 * <p>
 * 카카오맵은 유료 설정을 하지 않아 한도를 넘어도 요금은 나오지 않고 400(-10)으로 막힌다. 카카오모빌리티는 넘었을 때 막는지
 * 과금하는지 문서에 없어, 무료량보다 낮게 상한을 둔다. 이 카운터는 카카오 한도에 닿기 전에 우리가 멈추려는 것이다.
 * 서버 메모리에만 세므로 재시작하면 0부터 다시 센다 (그날은 실제보다 적게 셀 수 있다. 넘치면 카카오가 막고, 각 기능은 그때도 동작한다).
 */
@Slf4j
@Component
public class KakaoQuota {

	public enum Use {
		/** 장소 탭 이동 시간 */
		TRAVEL_TIME,
		/** 확정 탭 가는 길 */
		ROUTE,
		/** 확정 탭 택시비 (카카오모빌리티. 한도가 따로라 대중교통 두 기능과 나누지 않는다) */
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

	/**
	 * 오늘 남은 한도에서 count건을 한꺼번에 가져간다. 모자라면 하나도 가져가지 않는다:
	 * 이동 시간은 한 화면의 숫자를 모두 카카오로 채우지 못하면 추정으로 보여주므로, 일부만 부르면 한도만 쓴다.
	 *
	 * @return 가져갔으면 true
	 */
	public synchronized boolean tryAcquire(Use use, int count) {
		if (count <= 0) {
			return true;
		}
		resetIfNewDay();
		int next = used.getOrDefault(use, 0) + count;
		if (next > limits.get(use)) {
			if (!warned.getOrDefault(use, false)) {
				// 하루에 한 번만 남긴다 (한도를 넘은 뒤에는 요청마다 여기로 온다)
				log.warn("카카오 API 오늘 한도에 닿았습니다: {} {}건 사용, 상한 {}건", use, used.getOrDefault(use, 0),
					limits.get(use));
				warned.put(use, true);
			}
			return false;
		}
		used.put(use, next);
		return true;
	}

	/** 오늘 쓴 건수 (확인용) */
	public synchronized int used(Use use) {
		resetIfNewDay();
		return used.getOrDefault(use, 0);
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
