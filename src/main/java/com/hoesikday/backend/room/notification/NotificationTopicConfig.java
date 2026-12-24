package com.hoesikday.backend.room.notification;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class NotificationTopicConfig {

	public static final String TOPIC = "room-notifications";

	/** 동시에 처리할 수 있는 최대 개수. 나중에 바꾸면 같은 회식의 알림이 다른 파티션으로 가 순서가 섞일 수 있음 */
	static final int PARTITIONS = 6;

	@Bean
	public NewTopic roomNotificationsTopic() {
		return TopicBuilder.name(TOPIC).partitions(PARTITIONS).build();
	}
}
