package com.hoesikday.backend.push.service;

import com.hoesikday.backend.push.client.PushTarget;
import com.hoesikday.backend.push.client.WebPushClient;
import com.hoesikday.backend.push.config.WebPushProperties;
import com.hoesikday.backend.push.entity.PushSubscription;
import com.hoesikday.backend.push.repository.PushSubscriptionRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 한 사람에게 웹 푸시 전송. 푸시 서버의 응답을 기다리므로 API 요청 스레드에서 호출 금지 */
@Slf4j
@Component
public class PushSender {

	/** 전송을 한 번 시도한 결과 */
	private enum Result {
		SUCCESS,
		/** 만료·구독 해제 */
		EXPIRED,
		FAILED
	}

	private final WebPushClient webPushClient;
	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final WebPushProperties properties;
	private final JsonMapper jsonMapper;
	private final MeterRegistry meterRegistry;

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
	}

	/**
	 * 구독하지 않은 사용자는 생략, 404·410(만료·구독 해제)이면 구독 삭제.
	 *
	 * @throws PushDeliveryException 푸시 서버에 연결하지 못했거나 알림을 받지 않은 경우
	 */
	public void send(Long userId, PushMessage message) {
		if (!properties.enabled()) {
			log.info("VAPID 키가 없어 알림을 보내지 않습니다: {}", message.title());
			return;
		}
		Optional<PushTarget> target = pushSubscriptionRepository.findByUserId(userId).map(PushSubscription::target);
		if (target.isPresent()) {
			count(deliver(target.get(), jsonMapper.writeValueAsBytes(message)), 1);
		}
	}

	private Result deliver(PushTarget target, byte[] payload) {
		int status;
		try {
			status = webPushClient.send(target, payload);
		} catch (RuntimeException e) {
			throw failed("푸시 서버에 알림을 보내지 못했습니다 (" + host(target) + ", " + e.getClass().getSimpleName() + ")", true);
		}
		if (status == 404 || status == 410) {
			// 주소로 지우므로 그사이 새로 만든 구독은 유지
			pushSubscriptionRepository.deleteByEndpoint(target.endpoint());
			log.info("만료된 푸시 구독을 지웁니다 (상태 {})", status);
			return Result.EXPIRED;
		}
		if (status < 200 || status >= 300) {
			throw failed("푸시 서버가 알림을 받지 않았습니다 (" + host(target) + ", 상태 " + status + ")",
				status == 429 || status >= 500);
		}
		return Result.SUCCESS;
	}

	private PushDeliveryException failed(String message, boolean retryable) {
		count(Result.FAILED, 1);
		return new PushDeliveryException(message, retryable);
	}

	private void count(Result result, int amount) {
		meterRegistry.counter("hoesikday.push.deliveries", "result", result.name()).increment(amount);
	}

	/** 브라우저 식별자인 구독 주소 대신 푸시 서버만 기록 */
	private static String host(PushTarget target) {
		return URI.create(target.endpoint()).getHost();
	}
}
