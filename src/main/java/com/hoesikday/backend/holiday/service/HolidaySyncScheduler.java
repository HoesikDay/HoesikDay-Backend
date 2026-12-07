package com.hoesikday.backend.holiday.service;

import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 공휴일 자동 갱신: 서버가 뜬 직후 한 번, 그리고 매일 새벽 4시(한국 시간)에 올해·내년 공휴일을 받는다.
 * <ul>
 *   <li>매일: 임시공휴일은 정부 발표 후 며칠 안에 반영돼야 한다. 한 번에 24건(2년 × 12달)이라 하루 호출 한도에 비해 아주 적다</li>
 *   <li>내년까지: 연말에 내년 날짜를 후보로 고를 수 있어야 한다</li>
 * </ul>
 * {@code holiday.sync.enabled=false}면 만들지 않는다 (테스트, 데이터 적재 전용 실행).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "holiday.sync", name = "enabled", havingValue = "true")
public class HolidaySyncScheduler {

	private final HolidaySyncService holidaySyncService;
	private final Clock clock;

	/** 서버가 요청을 받기 시작한 뒤에 실행된다 (갱신이 느려도 서버 시작을 늦추지 않는다) */
	@EventListener(ApplicationReadyEvent.class)
	public void syncOnStartup() {
		syncThisAndNextYear();
	}

	@Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
	public void syncDaily() {
		syncThisAndNextYear();
	}

	private void syncThisAndNextYear() {
		int year = LocalDate.now(clock).getYear();
		holidaySyncService.sync(year);
		holidaySyncService.sync(year + 1);
	}
}
