package com.hoesikday.backend.room.notification;

import static org.springframework.transaction.event.TransactionPhase.BEFORE_COMMIT;

import com.hoesikday.backend.push.service.PushMessage;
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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 회식 웹 푸시 알림: 확정·변경·취소, 시작 3시간 전 리마인드.
 * 여기서는 보낼 알림을 저장만 하고, 전송은 NotificationPublisher → Kafka → NotificationConsumer 순서로 처리
 */
@Component
public class RoomPushNotifier {

	static final Duration REMIND_BEFORE = Duration.ofHours(3);
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;
	private final NotificationOutboxRepository outboxRepository;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public RoomPushNotifier(RoomRepository roomRepository, RoomMemberRepository roomMemberRepository,
		NotificationOutboxRepository outboxRepository, Clock clock, PlatformTransactionManager transactionManager) {
		this.roomRepository = roomRepository;
		this.roomMemberRepository = roomMemberRepository;
		this.outboxRepository = outboxRepository;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	public record Notification(Long roomId, NotificationType type, List<Long> userIds, PushMessage message) {
	}

	/** 확정·취소한 사람을 제외한 멤버의 알림을 확정과 같은 트랜잭션에 저장, 저장에 실패하면 확정도 함께 취소 */
	@TransactionalEventListener(phase = BEFORE_COMMIT)
	public void saveConfirmationChanged(RoomConfirmationChangedEvent event) {
		Notification notification = confirmationNotification(event);
		if (notification != null) {
			save(notification);
		}
	}

	/** 1분마다 시작 3시간 전이 된 확정 회식에 리마인드 전송 */
	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	public void remindUpcoming() {
		remind(LocalDateTime.now(clock));
	}

	/**
	 * 처리 일시와 알림을 한 트랜잭션에 저장해 한 번만 전송.
	 * 저장한 알림은 테스트 확인용으로 반환
	 */
	public List<Notification> remind(LocalDateTime now) {
		return transaction.execute(status -> markDue(now));
	}

	private List<Notification> markDue(LocalDateTime now) {
		// 서버가 여러 대여도 같은 리마인드를 두 번 저장하지 않도록 한 서버만 진행
		if (!roomRepository.tryLockForRemind()) {
			return List.of();
		}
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
		return message(room.getId(), title, body);
	}

	static PushMessage message(Long roomId, String title, String body) {
		return new PushMessage(title, body, "/meetings/" + roomId, "room-" + roomId);
	}
}
