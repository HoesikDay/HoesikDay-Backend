package com.hoesikday.backend.room.realtime;

import com.hoesikday.backend.room.event.RoomChangedEvent;
import com.hoesikday.backend.room.event.RoomEventType;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 회식방 SSE 연결을 관리하고, 트랜잭션이 커밋된 뒤 그 방의 모든 연결에 바뀐 종류 전송.
 * 연결 목록은 서버 메모리에 저장 (서버 1대 기준, 여러 대면 Redis Pub/Sub 필요).
 * 다른 탭·기기도 맞추기 위해 바꾼 본인에게도 전송, 놓친 이벤트는 다시 보내지 않음
 */
@Slf4j
@Component
public class RoomEventHub {

	/** 최대 연결 시간, 지나면 서버가 닫고 화면이 다시 연결 */
	static final Duration TIMEOUT = Duration.ofMinutes(30);

	/** 연결 직후 한 번 보내는 이벤트 이름 */
	static final String CONNECTED = "CONNECTED";

	/** 회식 ID → 연결 목록, 한 사람이 탭 여러 개로 연결 가능 */
	private final Map<Long, Set<Subscriber>> rooms = new ConcurrentHashMap<>();

	/** 참여 확인은 호출하는 쪽에서 먼저 처리 */
	public SseEmitter subscribe(Long roomId, Long userId) {
		SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
		Subscriber subscriber = new Subscriber(userId, emitter);
		rooms.computeIfAbsent(roomId, id -> ConcurrentHashMap.newKeySet()).add(subscriber);
		emitter.onCompletion(() -> remove(roomId, subscriber));
		// 타임아웃에 complete()를 호출하지 않으면 AsyncRequestTimeoutException이 발생해 서버 오류로 처리됨.
		// 탭을 닫거나 새로고침한 연결도 바로 알 수 없어 결국 여기서 정리
		emitter.onTimeout(() -> {
			remove(roomId, subscriber);
			emitter.complete();
		});
		emitter.onError(error -> remove(roomId, subscriber));

		// 이벤트가 올 때까지 프록시가 응답을 붙잡지 않도록 첫 이벤트를 바로 전송
		send(roomId, subscriber, SseEmitter.event().name(CONNECTED).data(Map.of("type", CONNECTED),
			MediaType.APPLICATION_JSON));
		return emitter;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRoomChanged(RoomChangedEvent event) {
		Set<Subscriber> subscribers = rooms.getOrDefault(event.roomId(), Set.of());
		String type = event.type().name();
		for (Subscriber subscriber : subscribers) {
			send(event.roomId(), subscriber,
				SseEmitter.event().name(type).data(Map.of("type", type), MediaType.APPLICATION_JSON));
		}

		if (event.type() == RoomEventType.ROOM_DELETED) {
			// 삭제된 방은 더 보낼 이벤트가 없어 연결 종료, 다시 연결하면 404
			subscribers.forEach(subscriber -> subscriber.emitter().complete());
			rooms.remove(event.roomId());
		} else if (event.leftUserId() != null) {
			// 나간 사람의 연결 종료, 다시 연결하면 404
			subscribers.stream()
				.filter(subscriber -> subscriber.userId().equals(event.leftUserId()))
				.forEach(subscriber -> subscriber.emitter().complete());
		}
	}

	/**
	 * 프록시·로드밸런서가 조용한 연결을 끊지 않도록(보통 60초) 주기적으로 주석 줄 전송.
	 * 실패하면 끊긴 연결로 보고 목록에서 제외
	 */
	@Scheduled(fixedRate = 25_000, initialDelay = 25_000)
	public void heartbeat() {
		rooms.forEach((roomId, subscribers) ->
			subscribers.forEach(subscriber -> send(roomId, subscriber, SseEmitter.event().comment("heartbeat"))));
	}

	/** 테스트·확인용 */
	public int connectionCount(Long roomId) {
		return rooms.getOrDefault(roomId, Set.of()).size();
	}

	/** 모든 회식방의 연결 수 */
	public int connectionCount() {
		return rooms.values().stream().mapToInt(Set::size).sum();
	}

	private void send(Long roomId, Subscriber subscriber, SseEmitter.SseEventBuilder event) {
		try {
			subscriber.emitter().send(event);
		} catch (IOException | IllegalStateException e) {
			// 화면이 닫혀 끊긴 연결(IOException) 또는 이미 끝난 연결(IllegalStateException).
			// IOException 뒤에는 서블릿 컨테이너와 Spring MVC가 정리하므로 completeWithError 호출 불필요
			log.debug("회식방 {} 연결로 보내지 못해 목록에서 뺍니다: {}", roomId, e.getMessage());
			remove(roomId, subscriber);
		}
	}

	private void remove(Long roomId, Subscriber subscriber) {
		rooms.computeIfPresent(roomId, (id, subscribers) -> {
			subscribers.remove(subscriber);
			return subscribers.isEmpty() ? null : subscribers;
		});
	}

	/** 같은 사람의 연결도 탭마다 구분 (equals가 emitter까지 비교) */
	private record Subscriber(Long userId, SseEmitter emitter) {
	}
}
