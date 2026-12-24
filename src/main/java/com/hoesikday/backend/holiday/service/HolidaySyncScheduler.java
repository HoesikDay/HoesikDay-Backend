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
 * 서버 시작 직후와 매일 새벽 4시(한국 시간)에 올해·내년 공휴일 갱신.
 * 임시공휴일을 며칠 안에 반영하고, 연말에 내년 날짜도 고를 수 있도록 설정
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "holiday.sync", name = "enabled", havingValue = "true")
public class HolidaySyncScheduler {

	private final HolidaySyncService holidaySyncService;
	private final Clock clock;

	/** 갱신이 느려도 서버 시작이 늦어지지 않도록 시작 완료 후 실행 */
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
