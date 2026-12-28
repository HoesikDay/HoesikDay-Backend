package com.hoesikday.backend.room.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.global.config.TimeConfig;
import com.hoesikday.backend.restaurant.entity.RestaurantCategory;
import com.hoesikday.backend.room.dto.CreateRoomRequest;
import com.hoesikday.backend.room.dto.CreateRoomResponse;
import com.hoesikday.backend.room.dto.JoinRoomRequest;
import com.hoesikday.backend.room.entity.NotificationOutbox;
import com.hoesikday.backend.room.entity.NotificationType;
import com.hoesikday.backend.room.entity.RoomDuration;
import com.hoesikday.backend.room.entity.RoomType;
import com.hoesikday.backend.room.repository.NotificationOutboxRepository;
import com.hoesikday.backend.room.service.RoomConfirmationService;
import com.hoesikday.backend.room.service.RoomService;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.support.TestAddresses;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import com.hoesikday.backend.vote.dto.AddVenueCandidateRequest;
import com.hoesikday.backend.vote.service.DateVoteService;
import com.hoesikday.backend.vote.service.VenueVoteService;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 알림이 확정과 함께 저장되고 Kafka로 발행되는지 실제 PostgreSQL과 Kafka로 확인 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NotificationPublisherTest {

	@Autowired
	private NotificationPublisher publisher;

	@Autowired
	private RoomPushNotifier notifier;

	@Autowired
	private NotificationOutboxRepository outboxRepository;

	// Spring Boot가 등록하는 빈과 제네릭 타입을 똑같이 맞춰야 교체 가능
	@MockitoSpyBean
	private KafkaTemplate<?, ?> kafkaTemplate;

	@Autowired
	private ConsumerFactory<String, String> consumerFactory;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private MeterRegistry meterRegistry;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private UserService userService;

	@Autowired
	private RoomService roomService;

	@Autowired
	private RoomConfirmationService roomConfirmationService;

	@Autowired
	private DateVoteService dateVoteService;

	@Autowired
	private VenueVoteService venueVoteService;

	private CreateUserResponse host;
	private CreateUserResponse member;
	private CreateRoomResponse room;
	private LocalDate date;
	private long dateOptionId;
	private long venueId;

	@BeforeEach
	void setUp() {
		clear();
		long station = PlaceFixtures.station(jdbcTemplate, "역삼", "2호선", 37.5006, 127.0364);
		host = createUser("박대리");
		member = createUser("김사원");
		room = roomService.create(host.userId(), new CreateRoomRequest(RoomType.OFFICIAL, "송년회",
			TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, LocalTime.of(19, 0), RoomDuration.TWO_HOURS, null, null));
		roomService.join(member.userId(), room.code(),
			new JoinRoomRequest(TestAddresses.GANGNAM, TestAddresses.GANGNAM_KEY, null));
		date = LocalDate.now(TimeConfig.KOREA).plusDays(3);
		dateVoteService.addDateOption(host.userId(), room.roomId(), date);
		dateOptionId = jdbcTemplate.queryForObject("SELECT max(id) FROM date_options", Long.class);
		venueVoteService.addCandidate(host.userId(), room.roomId(),
			new AddVenueCandidateRequest(null, "역삼 숯불갈비", station, RestaurantCategory.MEAT, null, null));
		venueId = jdbcTemplate.queryForObject("SELECT max(id) FROM venue_candidates", Long.class);
	}

	@AfterEach
	void clear() {
		reset(kafkaTemplate);
		jdbcTemplate.execute("TRUNCATE users, rooms, restaurants, subway_stations, notification_outbox, notification_deliveries CASCADE");
	}

	@Test
	void 확정하면_알림을_저장하고_회식_ID를_키로_발행한다() {
		confirm();

		NotificationOutbox outbox = outboxRepository.findAll().getFirst();
		assertThat(outbox.getType()).isEqualTo(NotificationType.CONFIRMED);
		assertThat(outbox.getUserIds()).containsExactly(member.userId());
		assertThat(outbox.getPublishedAt()).isNull();

		publisher.publishPending();

		assertThat(pendingCount()).isZero();
		assertThat(published(room.roomId())).singleElement().satisfies(message -> {
			assertThat(message.notificationId()).isEqualTo(outbox.getId());
			assertThat(message.userId()).isEqualTo(member.userId());
			assertThat(message.title()).isEqualTo("송년회 확정");
			assertThat(message.body()).endsWith("19:00 · 역삼 숯불갈비");
		});

		// 이미 발행한 알림은 다시 발행하지 않음
		publisher.publishPending();
		assertThat(published(room.roomId())).hasSize(1);
	}

	@Test
	void 확정이_취소된_트랜잭션이면_알림도_저장하지_않는다() {
		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
			confirm();
			throw new IllegalStateException("커밋 전 오류");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(outboxRepository.count()).isZero();
	}

	@Test
	void 리마인드도_저장한다() {
		confirm();
		notifier.remind(date.atTime(16, 0));

		assertThat(outboxRepository.findAll()).filteredOn(outbox -> outbox.getType() == NotificationType.REMIND)
			.singleElement()
			.satisfies(outbox -> assertThat(outbox.getUserIds())
				.containsExactlyInAnyOrder(host.userId(), member.userId()));
	}

	@Test
	void Kafka가_꺼져_있어도_확정되고_복구되면_순서대로_발행한다() {
		doReturn(CompletableFuture.failedFuture(new IllegalStateException("Kafka 꺼짐")))
			.when(kafkaTemplate).send(any(), any(), any());
		confirm();
		roomConfirmationService.cancel(host.userId(), room.roomId());
		publisher.publishPending();
		doThrow(new IllegalStateException("Kafka 꺼짐")).when(kafkaTemplate).send(any(), any(), any());
		publisher.publishPending();
		assertThat(pendingCount()).isEqualTo(2);
		assertThat(meterRegistry.get("hoesikday.notification.pending").gauge().value()).isEqualTo(2);

		reset(kafkaTemplate);
		publisher.publishPending();

		assertThat(pendingCount()).isZero();
		assertThat(published(room.roomId())).extracting(NotificationMessage::type)
			.containsExactly(NotificationType.CONFIRMED, NotificationType.CANCELED);
	}

	@Test
	void 한_묶음보다_많이_밀려도_모두_발행한다() {
		int count = NotificationPublisher.BATCH_SIZE * 2 + 1;
		IntStream.range(0, count).forEach(i -> save(room.roomId(), "알림 " + i));

		publisher.publishPending();

		assertThat(pendingCount()).isZero();
		assertThat(published(room.roomId())).extracting(NotificationMessage::title)
			.containsExactlyElementsOf(IntStream.range(0, count).mapToObj(i -> "알림 " + i).toList());
	}

	@Test
	void 다른_서버가_발행_중인_회식의_알림은_기다린다() {
		long otherRoomId = room.roomId() + 1_000_000;
		long claimed = save(room.roomId(), "다른 서버가 발행 중");
		save(room.roomId(), "같은 회식의 다음 알림");
		save(otherRoomId, "다른 회식");
		claimUntil(claimed, LocalDateTime.now(TimeConfig.KOREA).plusMinutes(1));

		publisher.publishPending();
		assertThat(published(room.roomId())).isEmpty();
		assertThat(published(otherRoomId)).hasSize(1);

		// 그 서버가 꺼져 시간이 지나면 이어서 발행
		claimUntil(claimed, LocalDateTime.now(TimeConfig.KOREA).minusSeconds(1));
		publisher.publishPending();
		assertThat(published(room.roomId())).extracting(NotificationMessage::title)
			.containsExactly("다른 서버가 발행 중", "같은 회식의 다음 알림");
	}

	@Test
	void 발행한_지_7일이_지난_알림만_지운다() {
		long old = save(room.roomId(), "오래된 알림");
		long recent = save(room.roomId(), "최근 알림");
		long pending = save(room.roomId(), "발행 대기");
		LocalDateTime now = LocalDateTime.now(TimeConfig.KOREA);
		outboxRepository.markPublished(List.of(old), now.minusDays(8));
		outboxRepository.markPublished(List.of(recent), now.minusDays(6));

		publisher.deleteOld();

		assertThat(outboxRepository.findAll()).extracting(NotificationOutbox::getId)
			.containsExactlyInAnyOrder(recent, pending);
	}

	private void confirm() {
		roomConfirmationService.confirm(host.userId(), room.roomId(), dateOptionId, venueId);
	}

	private long save(long roomId, String title) {
		return outboxRepository.save(NotificationOutbox.builder()
			.roomId(roomId)
			.type(NotificationType.CONFIRMED)
			.userIds(List.of(member.userId()))
			.title(title)
			.body("본문")
			.build()).getId();
	}

	private void claimUntil(long id, LocalDateTime until) {
		jdbcTemplate.update("UPDATE notification_outbox SET claimed_until = ? WHERE id = ?", until, id);
	}

	private int pendingCount() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM notification_outbox WHERE published_at IS NULL",
			Integer.class);
	}

	/** 토픽 전체에서 이 회식의 알림만 순서대로 조회, 토픽은 테스트끼리 공유 */
	private List<NotificationMessage> published(long roomId) {
		List<TopicPartition> partitions = IntStream.range(0, NotificationTopicConfig.PARTITIONS)
			.mapToObj(i -> new TopicPartition(NotificationTopicConfig.TOPIC, i))
			.toList();
		try (Consumer<String, String> consumer = consumerFactory.createConsumer("test", null)) {
			consumer.assign(partitions);
			long total = consumer.endOffsets(partitions).values().stream().mapToLong(Long::longValue).sum();
			if (total == 0) {
				return List.of();
			}
			consumer.seekToBeginning(partitions);
			return StreamSupport.stream(
					KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(10), (int) total).spliterator(), false)
				.filter(record -> record.key().equals(String.valueOf(roomId)))
				.map(record -> jsonMapper.readValue(record.value(), NotificationMessage.class))
				.toList();
		}
	}

	private CreateUserResponse createUser(String name) {
		return userService.create(new CreateUserRequest(name, null, null, null, null, null, null, null, null), "JUnit");
	}
}
