package com.hoesikday.backend.push.service;

import com.hoesikday.backend.push.client.PushTarget;
import com.hoesikday.backend.push.client.WebPushClient;
import com.hoesikday.backend.push.config.WebPushProperties;
import com.hoesikday.backend.push.entity.PushSubscription;
import com.hoesikday.backend.push.repository.PushSubscriptionRepository;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.util.Collection;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 웹 푸시 전송. 확정 API 응답과 SSE heartbeat가 늦어지지 않도록 푸시 서버 호출만 전용 스레드에서 실행.
 * Executor 빈이 생기면 Spring Boot의 기본 실행기 설정이 바뀔 수 있어 빈 등록 제외
 */
@Slf4j
@Component
public class PushSender {

	private static final int THREADS = 2;
	/** 푸시 서버가 오래 막혔을 때 메모리를 지키기 위한 상한, 넘으면 버림 */
	private static final int QUEUE_CAPACITY = 1_000;

	/** 구독 하나에 보낸 결과 */
	private enum Result {
		SUCCESS,
		/** 만료·구독 해제 */
		EXPIRED,
		FAILED,
		/** 밀린 알림이 많아 보내지 않음 */
		DROPPED
	}

	private final WebPushClient webPushClient;
	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final WebPushProperties properties;
	private final JsonMapper jsonMapper;
	private final MeterRegistry meterRegistry;
	private final ThreadPoolTaskExecutor executor;

	public PushSender(WebPushClient webPushClient, PushSubscriptionRepository pushSubscriptionRepository,
		WebPushProperties properties, JsonMapper jsonMapper, MeterRegistry meterRegistry) {
		this.webPushClient = webPushClient;
		this.pushSubscriptionRepository = pushSubscriptionRepository;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.meterRegistry = meterRegistry;
		// 한 번도 없던 결과도 0으로 보이도록 미리 등록
		for (Result result : Result.values()) {
			count(result, 0);
		}
		this.executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(THREADS);
		executor.setMaxPoolSize(THREADS);
		executor.setQueueCapacity(QUEUE_CAPACITY);
		executor.setThreadNamePrefix("push-");
		// 서버 종료 시 밀린 알림을 잠시 기다려 전송
		executor.setWaitForTasksToCompleteOnShutdown(true);
		executor.setAwaitTerminationSeconds(10);
		executor.initialize();
	}

	/**
	 * 구독은 바로 조회하고 전송은 기다리지 않음, 구독하지 않은 사용자는 제외.
	 * 404·410(만료·구독 해제)이면 구독 삭제, 다른 실패는 로그만 기록
	 */
	public void send(Collection<Long> userIds, PushMessage message) {
		if (userIds.isEmpty()) {
			return;
		}
		if (!properties.enabled()) {
			log.info("VAPID 키가 없어 알림을 보내지 않습니다: {} (받을 사람 {}명)", message.title(), userIds.size());
			return;
		}
		List<PushTarget> targets = pushSubscriptionRepository.findByUserIdIn(userIds).stream()
			.map(PushSubscription::target)
			.toList();
		if (targets.isEmpty()) {
			return;
		}
		byte[] payload = jsonMapper.writeValueAsBytes(message);
		try {
			executor.execute(() -> targets.forEach(target -> count(deliver(target, payload), 1)));
		} catch (TaskRejectedException e) {
			log.warn("밀린 알림이 많아 이번 알림을 보내지 않습니다: {}", message.title());
			count(Result.DROPPED, targets.size());
		}
	}

	private Result deliver(PushTarget target, byte[] payload) {
		try {
			int status = webPushClient.send(target, payload);
			if (status == 404 || status == 410) {
				// 주소로 지우므로 그사이 새로 만든 구독은 유지
				pushSubscriptionRepository.deleteByEndpoint(target.endpoint());
				log.info("만료된 푸시 구독을 지웁니다 (상태 {})", status);
				return Result.EXPIRED;
			}
			if (status < 200 || status >= 300) {
				log.warn("푸시 서버가 알림을 받지 않았습니다 (상태 {}, {})", status, host(target));
				return Result.FAILED;
			}
			return Result.SUCCESS;
		} catch (RuntimeException e) {
			log.warn("푸시 서버에 알림을 보내지 못했습니다 ({}): {}", host(target), e.toString());
			return Result.FAILED;
		}
	}

	private void count(Result result, int amount) {
		meterRegistry.counter("hoesikday.push.deliveries", "result", result.name()).increment(amount);
	}

	/** 브라우저 식별자인 구독 주소 대신 푸시 서버만 로그에 기록 */
	private static String host(PushTarget target) {
		return java.net.URI.create(target.endpoint()).getHost();
	}

	@PreDestroy
	void shutdown() {
		executor.shutdown();
	}
}
