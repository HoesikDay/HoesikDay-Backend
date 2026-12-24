package com.hoesikday.backend.room.notification;

import static org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT;
import static org.springframework.transaction.event.TransactionPhase.BEFORE_COMMIT;

import com.hoesikday.backend.push.service.PushMessage;
import com.hoesikday.backend.push.service.PushSender;
import com.hoesikday.backend.room.entity.NotificationOutbox;
import com.hoesikday.backend.room.entity.NotificationType;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.event.RoomConfirmationChangedEvent;
import com.hoesikday.backend.room.repository.NotificationOutboxRepository;
import com.hoesikday.backend.room.repository.RoomMemberRepository;
import com.hoesikday.backend.room.repository.RoomRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 회식 웹 푸시 알림: 확정·변경·취소, 시작 3시간 전 리마인드.
 * 느린 푸시 서버 호출은 PushSender의 전용 스레드에서 처리, 알림이 실패해도 확정 요청은 성공
 */
@Slf4j
@Component
public class RoomPushNotifier {

	static final Duration REMIND_BEFORE = Duration.ofHours(3);
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;
	private final NotificationOutboxRepository outboxRepository;
	private final PushSender pushSender;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public RoomPushNotifier(RoomRepository roomRepository, RoomMemberRepository roomMemberRepository,
		NotificationOutboxRepository outboxRepository, PushSender pushSender, Clock clock,
		PlatformTransactionManager transactionManager) {
		this.roomRepository = roomRepository;
		this.roomMemberRepository = roomMemberRepository;
		this.outboxRepository = outboxRepository;
		this.pushSender = pushSender;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	public record Notification(Long roomId, NotificationType type, List<Long> userIds, PushMessage message) {
	}

	/** 확정과 같은 트랜잭션에 알림 저장, 저장에 실패하면 확정도 함께 취소 */
	@TransactionalEventListener(phase = BEFORE_COMMIT)
	public void saveConfirmationChanged(RoomConfirmationChangedEvent event) {
		Notification notification = confirmationNotification(event);
		if (notification != null) {
			save(notification);
		}
	}

	/**
	 * 확정·취소한 사람을 제외한 멤버에게 커밋 뒤 전송.
	 * 확정한 트랜잭션의 영속성 컨텍스트가 아직 열려 있어 회식과 확정 날짜·장소를 그대로 조회 가능
	 */
	@TransactionalEventListener(phase = AFTER_COMMIT)
	public void onConfirmationChanged(RoomConfirmationChangedEvent event) {
		try {
			Notification notification = confirmationNotification(event);
			if (notification != null) {
				pushSender.send(notification.userIds(), notification.message());
			}
		} catch (RuntimeException e) {
			// 커밋 뒤에 예외를 던지면 확정은 됐는데 응답만 500이 되므로 로그만 기록
			log.warn("회식 {} 확정 알림을 보내지 못했습니다.", event.roomId(), e);
		}
	}

	/** 1분마다 시작 3시간 전이 된 확정 회식에 리마인드 전송 */
	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	public void remindUpcoming() {
		remind(LocalDateTime.now(clock));
	}

	/**
	 * 중복 발송을 막기 위해 처리 일시를 먼저 저장하므로, 전송에 실패해도 재전송 없음.
	 * 보낸 알림은 테스트 확인용으로 반환
	 */
	public List<Notification> remind(LocalDateTime now) {
		List<Notification> due = transaction.execute(status -> markDue(now));
		for (Notification notification : due) {
			pushSender.send(notification.userIds(), notification.message());
		}
		return due;
	}

	private List<Notification> markDue(LocalDateTime now) {
		LocalDate today = now.toLocalDate();
		List<Notification> due = new ArrayList<>();
		// 3시간 안에 시작하는 회식의 날짜는 오늘 또는 내일 (자정 넘어 시작)
		for (Room room : roomRepository.findConfirmedNotReminded(today, today.plusDays(1))) {
			LocalDateTime startAt = room.confirmedStartAt();
			LocalDateTime remindAt = startAt.minus(REMIND_BEFORE);
			if (now.isBefore(remindAt)) {
				continue;
			}
			room.markReminded(now);
			// 3시간 안에 확정됐으면 확정 알림을 방금 받았고, 이미 시작했으면 늦어서 제외
			boolean confirmedLate = room.getConfirmedAt().isAfter(remindAt);
			if (confirmedLate || !now.isBefore(startAt)) {
				continue;
			}
			List<Long> attendees = recipients(room, RoomMember::isAttending);
			Notification notification = new Notification(room.getId(), NotificationType.REMIND, attendees,
				message(room, room.getTitle() + " 곧 시작해요", schedule(room)));
			save(notification);
			due.add(notification);
		}
		return due;
	}

	private Notification confirmationNotification(RoomConfirmationChangedEvent event) {
		Room room = roomRepository.findById(event.roomId()).orElse(null);
		// 그사이 삭제됐거나, 확정 알림인데 이미 취소됐으면 제외 (취소 알림은 별도 전송)
		if (room == null
			|| (event.change() != RoomConfirmationChangedEvent.Change.CANCELED && !room.isConfirmed())) {
			return null;
		}
		List<Long> userIds = recipients(room, member -> !member.getUser().getId().equals(event.actorUserId()));
		PushMessage message = switch (event.change()) {
			case CONFIRMED -> message(room, room.getTitle() + " 확정", schedule(room));
			case CHANGED -> message(room, room.getTitle() + " 일정이 바뀌었어요", schedule(room));
			case CANCELED -> message(room, room.getTitle() + " 확정이 취소됐어요", "날짜·장소 투표가 다시 열렸어요");
		};
		NotificationType type = switch (event.change()) {
			case CONFIRMED -> NotificationType.CONFIRMED;
			case CHANGED -> NotificationType.CHANGED;
			case CANCELED -> NotificationType.CANCELED;
		};
		return new Notification(room.getId(), type, userIds, message);
	}

	/** 받을 사람이 없으면 저장 생략 */
	private void save(Notification notification) {
		if (notification.userIds().isEmpty()) {
			return;
		}
		outboxRepository.save(NotificationOutbox.builder()
			.roomId(notification.roomId())
			.type(notification.type())
			.userIds(notification.userIds())
			.title(notification.message().title())
			.body(notification.message().body())
			.build());
	}

	/** 참여 중인 멤버 중 조건에 맞는 사용자 ID */
	private List<Long> recipients(Room room, Predicate<RoomMember> filter) {
		return roomMemberRepository.findActiveMembersWithUser(room).stream()
			.filter(filter)
			.map(member -> member.getUser().getId())
			.toList();
	}

	/** 예: 12월 20일 (금) 19:00 · 역삼 숯불갈비 */
	private static String schedule(Room room) {
		return room.confirmedDate().format(DATE) + " " + room.getTimeStart().format(TIME)
			+ " · " + room.getConfirmedVenue().getName();
	}

	private static PushMessage message(Room room, String title, String body) {
		return new PushMessage(title, body, "/meetings/" + room.getId(), "room-" + room.getId());
	}
}
