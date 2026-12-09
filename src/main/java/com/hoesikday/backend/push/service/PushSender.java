package com.hoesikday.backend.push.service;

import com.hoesikday.backend.push.client.PushTarget;
import com.hoesikday.backend.push.client.WebPushClient;
import com.hoesikday.backend.push.config.WebPushProperties;
import com.hoesikday.backend.push.entity.PushSubscription;
import com.hoesikday.backend.push.repository.PushSubscriptionRepository;
import jakarta.annotation.PreDestroy;
import java.util.Collection;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 사용자들에게 웹 푸시를 보낸다.
 * <p>
 * 받을 구독은 부른 스레드에서 바로 읽고(짧은 조회), 푸시 서버 호출만 전용 스레드에서 한다.
 * 푸시 서버 호출은 받을 사람 수만큼 HTTP 요청이라 느릴 수 있어서, 확정 API 응답과
 * SSE heartbeat(같은 스케줄러 스레드)가 알림 때문에 늦어지지 않게 하려는 것이다.
 * 실행기는 빈으로 등록하지 않는다: Executor 빈이 생기면 Spring Boot의 기본 실행기 설정이 바뀔 수 있어서다.
 */
@Slf4j
@Component
public class PushSender {

	private static final int THREADS = 2;
	/** 밀린 알림 작업이 이보다 많으면 버린다 (푸시 서버가 오래 막혔을 때 메모리를 지키려고) */
	private static final int QUEUE_CAPACITY = 1_000;

	private final WebPushClient webPushClient;
	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final WebPushProperties properties;
	private final JsonMapper jsonMapper;
	private final ThreadPoolTaskExecutor executor;

	public PushSender(WebPushClient webPushClient, PushSubscriptionRepository pushSubscriptionRepository,
		WebPushProperties properties, JsonMapper jsonMapper) {
		this.webPushClient = webPushClient;
		this.pushSubscriptionRepository = pushSubscriptionRepository;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(THREADS);
		executor.setMaxPoolSize(THREADS);
		executor.setQueueCapacity(QUEUE_CAPACITY);
		executor.setThreadNamePrefix("push-");
		// 서버가 꺼질 때 밀린 알림을 잠깐 마저 보낸다
		executor.setWaitForTasksToCompleteOnShutdown(true);
		executor.setAwaitTerminationSeconds(10);
		executor.initialize();
	}

	/**
	 * 사용자들의 구독으로 알림을 보낸다. 구독하지 않은 사람은 건너뛴다.
	 * 구독은 지금 읽고, 푸시 서버 호출은 전용 스레드에서 한다 (이 메서드는 기다리지 않는다).
	 * 푸시 서버가 404·410(만료·구독 해제)을 주면 그 구독을 지우고, 다른 실패는 로그만 남긴다.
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
			executor.execute(() -> targets.forEach(target -> deliver(target, payload)));
		} catch (TaskRejectedException e) {
			log.warn("밀린 알림이 많아 이번 알림을 보내지 않습니다: {}", message.title());
		}
	}

	private void deliver(PushTarget target, byte[] payload) {
		try {
			int status = webPushClient.send(target, payload);
			if (status == 404 || status == 410) {
				// 그사이 같은 사용자가 새로 구독했으면 주소가 달라 지워지지 않는다
				pushSubscriptionRepository.deleteByEndpoint(target.endpoint());
				log.info("만료된 푸시 구독을 지웁니다 (상태 {})", status);
			} else if (status < 200 || status >= 300) {
				log.warn("푸시 서버가 알림을 받지 않았습니다 (상태 {}, {})", status, host(target));
			}
		} catch (RuntimeException e) {
			log.warn("푸시 서버에 알림을 보내지 못했습니다 ({}): {}", host(target), e.toString());
		}
	}

	/** 로그에는 구독 주소 전체(브라우저 식별자)를 남기지 않고 푸시 서버만 남긴다 */
	private static String host(PushTarget target) {
		return java.net.URI.create(target.endpoint()).getHost();
	}

	@PreDestroy
	void shutdown() {
		executor.shutdown();
	}
}
