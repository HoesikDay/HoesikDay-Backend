package com.hoesikday.backend.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.room.controller.RoomEventController;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMapping;

class MetricsConfigTest {

	private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

	MetricsConfigTest() {
		registry.config().meterFilter(new MetricsConfig().excludeSseResponseTime());
	}

	@Test
	void SSE_연결_시간은_응답_시간에서_제외한다() {
		registry.timer("http.server.requests", "uri", MetricsConfig.SSE_URI).record(Duration.ofMinutes(30));
		registry.timer("http.server.requests", "uri", "/api/rooms/{roomId}").record(Duration.ofMillis(20));

		assertThat(registry.find("http.server.requests").timers()).singleElement()
			.satisfies(timer -> assertThat(timer.getId().getTag("uri")).isEqualTo("/api/rooms/{roomId}"));
	}

	@Test
	void 제외하는_주소는_실제_SSE_주소와_같다() {
		assertThat(RoomEventController.class.getAnnotation(RequestMapping.class).value())
			.containsExactly(MetricsConfig.SSE_URI);
	}
}
