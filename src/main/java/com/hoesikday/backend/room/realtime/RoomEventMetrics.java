package com.hoesikday.backend.room.realtime;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 현재 SSE 연결 수를 지표로 공개. 끊긴 연결은 다음 heartbeat에서 정리되므로 실제보다 잠시 많을 수 있음 */
@Component
@RequiredArgsConstructor
public class RoomEventMetrics implements MeterBinder {

	private final RoomEventHub roomEventHub;

	@Override
	public void bindTo(MeterRegistry registry) {
		Gauge.builder("hoesikday.sse.connections", roomEventHub, RoomEventHub::connectionCount)
			.description("회식방 SSE 연결 수")
			.register(registry);
	}
}
