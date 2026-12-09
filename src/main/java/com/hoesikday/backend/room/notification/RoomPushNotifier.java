package com.hoesikday.backend.room.notification;

import static org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT;

import com.hoesikday.backend.push.service.PushMessage;
import com.hoesikday.backend.push.service.PushSender;
import com.hoesikday.backend.room.entity.Room;
import com.hoesikday.backend.room.entity.RoomMember;
import com.hoesikday.backend.room.event.RoomConfirmationChangedEvent;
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
 * 회식 알림 (웹 푸시): 확정·확정 바꾸기·확정 취소, 시작 3시간 전 리마인드.
 * <p>
 * 받을 사람과 내용은 바로 읽고(짧은 조회), 느린 푸시 서버 호출만 {@link PushSender}가 전용 스레드에서 한다.
 * 알림이 실패해도 확정 요청은 실패하지 않는다 (로그만 남긴다).
 */
@Slf4j
@Component
public class RoomPushNotifier {

	/** 시작 몇 시간 전에 리마인드를 보내는지 */
	static final Duration REMIND_BEFORE = Duration.ofHours(3);
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	private final RoomRepository roomRepository;
	private final RoomMemberRepository roomMemberRepository;
	private final PushSender pushSender;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public RoomPushNotifier(RoomRepository roomRepository, RoomMemberRepository roomMemberRepository,
		PushSender pushSender, Clock clock, PlatformTransactionManager transactionManager) {
		this.roomRepository = roomRepository;
		this.roomMemberRepository = roomMemberRepository;
		this.pushSender = pushSender;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/** 알림 하나와 받을 사람들 */
	public record Notification(List<Long> userIds, PushMessage message) {
	}

	/**
	 * 확정이 커밋된 뒤에 멤버(확정·취소한 사람 제외)에게 알린다. 실패한 요청(롤백)은 알리지 않는다.
	 * 커밋 뒤라 확정한 트랜잭션의 영속성 컨텍스트가 아직 열려 있어, 회식과 확정 날짜·장소를 그대로 읽는다.
	 */
	@TransactionalEventListener(phase = AFTER_COMMIT)
	public void onConfirmationChanged(RoomConfirmationChangedEvent event) {
		try {
			Notification notification = confirmationNotification(event);
			if (notification != null) {
				pushSender.send(notification.userIds(), notification.message());
			}
		} catch (RuntimeException e) {
			// 커밋 뒤라 여기서 예외를 던지면 확정은 됐는데 응답만 500이 된다
			log.warn("회식 {} 확정 알림을 보내지 못했습니다.", event.roomId(), e);
		}
	}

	/** 1분마다 시작 3시간 전이 된 확정 회식에 리마인드를 보낸다 */
	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	public void remindUpcoming() {
		remind(LocalDateTime.now(clock));
	}

	/**
	 * {@code now} 기준으로 리마인드할 회식을 찾아 처리했다고 남기고 보낸다.
	 * 처리했다고 먼저 남기므로 보내다 실패해도 다시 보내지 않는다 (두 번 가는 것보다 낫다고 본다).
	 *
	 * @return 보낸 알림들 (테스트에서 확인한다)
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
		// 시작 3시간 전 안쪽인 회식은 오늘 아니면 내일(자정 넘어 시작) 회식이다
		for (Room room : roomRepository.findConfirmedNotReminded(today, today.plusDays(1))) {
			LocalDateTime startAt = room.confirmedStartAt();
			LocalDateTime remindAt = startAt.minus(REMIND_BEFORE);
			if (now.isBefore(remindAt)) {
				continue;
			}
			room.markReminded(now);
			// 3시간 안쪽에 확정됐으면 확정 알림을 방금 받았다. 이미 시작했으면(서버가 꺼져 있었으면) 늦었다
			boolean confirmedLate = room.getConfirmedAt().isAfter(remindAt);
			if (confirmedLate || !now.isBefore(startAt)) {
				continue;
			}
			List<Long> attendees = recipients(room, RoomMember::isAttending);
			due.add(new Notification(attendees, message(room, room.getTitle() + " 곧 시작해요", schedule(room))));
		}
		return due;
	}

	private Notification confirmationNotification(RoomConfirmationChangedEvent event) {
		Room room = roomRepository.findById(event.roomId()).orElse(null);
		// 그사이 삭제됐거나, 확정 알림인데 그사이 취소됐으면 보내지 않는다 (취소 알림이 따로 간다)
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
		return new Notification(userIds, message);
	}

	/** 지금 참여 중인 멤버 중 조건에 맞는 사람들의 사용자 ID */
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
