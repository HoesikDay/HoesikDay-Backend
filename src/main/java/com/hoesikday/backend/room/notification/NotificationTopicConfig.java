package com.hoesikday.backend.room.notification;

import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class NotificationTopicConfig {

	public static final String TOPIC = "room-notifications";
	public static final String DLT = TOPIC + "-dlt";

	/** 동시에 처리할 수 있는 최대 개수. 나중에 바꾸면 같은 회식의 알림이 다른 파티션으로 가 순서가 섞일 수 있음 */
	static final int PARTITIONS = 6;

	/** 늦은 알림은 의미가 없어 3일만 보관, 처리 기록(NotificationPublisher.RETENTION)보다 짧아야 중복 확인 가능 */
	@Bean
	public NewTopic roomNotificationsTopic() {
		return TopicBuilder.name(TOPIC).partitions(PARTITIONS)
			.config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(Duration.ofDays(3).toMillis()))
			.build();
	}

	/** 끝까지 보내지 못한 알림. 실패한 메시지를 같은 번호의 파티션에 넣으므로 파티션 수를 같게 설정 */
	@Bean
	public NewTopic roomNotificationsDltTopic() {
		return TopicBuilder.name(DLT).partitions(PARTITIONS).build();
	}
}
