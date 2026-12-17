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
 * 회식방 실시간 연결(SSE)을 들고 있다가, 회식방이 바뀌면 그 방의 연결 모두에 바뀐 종류를 보낸다.
 * <ul>
 *   <li>연결 목록은 서버 메모리에 둔다 (서버 1대 기준). 서버가 여러 대가 되면 Redis Pub/Sub으로 서버끼리 이벤트를 나눈다</li>
 *   <li>이벤트는 트랜잭션이 커밋된 뒤에 보낸다 ({@link TransactionPhase#AFTER_COMMIT}). 롤백된 요청은 보내지 않는다</li>
 *   <li>바꾼 사람 본인에게도 보낸다 (다른 탭·기기 화면도 맞추기 위해)</li>
 *   <li>보내다 실패한 연결(이미 끊긴 연결)은 목록에서 빼고, 다른 연결에는 계속 보낸다</li>
 *   <li>연결은 {@link #TIMEOUT} 뒤 서버가 닫는다. 화면은 다시 연결하고 데이터를 전부 다시 불러온다 (놓친 이벤트를 다시 보내지 않는다)</li>
 * </ul>
 * 이벤트 하나는 {@code event: VENUE_CANDIDATES_CHANGED}, {@code data: {"type":"VENUE_CANDIDATES_CHANGED"}} 모양이다.
 */
@Slf4j
@Component
public class RoomEventHub {

	/** 연결을 열어 두는 최대 시간. 지나면 서버가 닫고 화면이 다시 연결한다 */
	static final Duration TIMEOUT = Duration.ofMinutes(30);

	/** 연결되자마자 한 번 보내는 이벤트 이름 (화면이 "연결됨"을 알 수 있게) */
	static final String CONNECTED = "CONNECTED";

	/** 회식 ID → 그 방의 연결들. 한 사람이 탭 여러 개로 연결할 수 있다 */
	private final Map<Long, Set<Subscriber>> rooms = new ConcurrentHashMap<>();

	/**
	 * 회식방 연결을 만든다. 참여 확인은 부르는 쪽이 먼저 한다.
	 */
	public SseEmitter subscribe(Long roomId, Long userId) {
		SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
		Subscriber subscriber = new Subscriber(userId, emitter);
		rooms.computeIfAbsent(roomId, id -> ConcurrentHashMap.newKeySet()).add(subscriber);
		emitter.onCompletion(() -> remove(roomId, subscriber));
		// 타임아웃에 complete()를 부르지 않으면 Spring MVC가 AsyncRequestTimeoutException을 던져 서버 오류로 처리한다.
		// 탭을 닫거나 새로고침한 연결도 서버는 바로 알 수 없어 결국 여기로 정리된다
		emitter.onTimeout(() -> {
			remove(roomId, subscriber);
			emitter.complete();
		});
		emitter.onError(error -> remove(roomId, subscriber));

		// 응답 헤더와 첫 이벤트를 바로 보내 연결을 연다 (이벤트가 올 때까지 기다리면 프록시가 응답을 붙잡고 있을 수 있다)
		send(roomId, subscriber, SseEmitter.event().name(CONNECTED).data(Map.of("type", CONNECTED),
			MediaType.APPLICATION_JSON));
		return emitter;
	}

	/** 회식방이 바뀐 트랜잭션이 커밋되면 그 방 연결 모두에 바뀐 종류를 보낸다 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRoomChanged(RoomChangedEvent event) {
		Set<Subscriber> subscribers = rooms.getOrDefault(event.roomId(), Set.of());
		String type = event.type().name();
		for (Subscriber subscriber : subscribers) {
			send(event.roomId(), subscriber,
				SseEmitter.event().name(type).data(Map.of("type", type), MediaType.APPLICATION_JSON));
		}

		if (event.type() == RoomEventType.ROOM_DELETED) {
			// 삭제된 방에는 더 보낼 것이 없다. 다시 연결하면 404다
			subscribers.forEach(subscriber -> subscriber.emitter().complete());
			rooms.remove(event.roomId());
		} else if (event.leftUserId() != null) {
			// 나간 사람은 더 볼 수 없다 (다시 연결하면 404). 다른 사람에게는 위에서 MEMBERS_CHANGED를 보냈다
			subscribers.stream()
				.filter(subscriber -> subscriber.userId().equals(event.leftUserId()))
				.forEach(subscriber -> subscriber.emitter().complete());
		}
	}

	/**
	 * 연결이 끊기지 않게 주기적으로 주석 줄을 보낸다. 프록시·로드밸런서는 한동안 아무것도 오지 않는 연결을 끊는다 (보통 60초).
	 * 보내다 실패하면 끊긴 연결이라 목록에서 뺀다.
	 */
	@Scheduled(fixedRate = 25_000, initialDelay = 25_000)
	public void heartbeat() {
		rooms.forEach((roomId, subscribers) ->
			subscribers.forEach(subscriber -> send(roomId, subscriber, SseEmitter.event().comment("heartbeat"))));
	}

	/** 지금 열린 연결 수 (테스트·확인용) */
	public int connectionCount(Long roomId) {
		return rooms.getOrDefault(roomId, Set.of()).size();
	}

	private void send(Long roomId, Subscriber subscriber, SseEmitter.SseEventBuilder event) {
		try {
			subscriber.emitter().send(event);
		} catch (IOException | IllegalStateException e) {
			// 화면이 닫혀 끊긴 연결 (IOException) 또는 이미 끝난 연결 (IllegalStateException).
			// IOException 뒤에는 completeWithError를 부르지 않는다: 서블릿 컨테이너가 오류를 알리고 Spring MVC가 정리한다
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

	/** 연결 하나. 같은 사람의 연결도 탭마다 다르다 (record의 equals가 emitter까지 비교한다) */
	private record Subscriber(Long userId, SseEmitter emitter) {
	}
}
