package com.hoesikday.backend.route.service;

import java.time.Duration;

/** 하루 사용량 저장소. 저장소에 연결하지 못하면 예외 발생 */
public interface QuotaStore {

	/** 더한 값이 limit 이하일 때만 더하고 true, 넘으면 그대로 두고 false. 확인과 증가를 나눌 수 없게 처리 */
	boolean addWithinLimit(String key, int count, int limit, Duration timeToLive);

	/** 기록이 없으면 0 */
	int get(String key);
}
