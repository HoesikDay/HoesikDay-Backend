package com.hoesikday.backend.global.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 외부 API 호출 지표를 PC 안의 가짜 HTTP 서버로 확인 */
class RestClientsTest {

	private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
	private HttpServer server;
	private RestClient client;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		respond("/ok", 200);
		respond("/limit", 400);
		server.start();

		ObservationRegistry observations = ObservationRegistry.create();
		observations.observationConfig().observationHandler(new DefaultMeterObservationHandler(meters));
		client = RestClients.create("http://localhost:" + server.getAddress().getPort(), Duration.ofSeconds(2),
			Duration.ofSeconds(2), observations);
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	void 호출_수와_시간을_기록하고_좌표는_태그에_넣지_않는다() {
		client.get().uri(uri -> uri.path("/ok").queryParam("start_x", "127.0365").build()).retrieve().toBodilessEntity();

		Timer timer = meters.get("http.client.requests").timer();
		assertThat(timer.count()).isEqualTo(1);
		assertThat(timer.getId().getTag("client.name")).isEqualTo("localhost");
		assertThat(timer.getId().getTag("outcome")).isEqualTo("SUCCESS");
		assertThat(timer.getId().getTags()).extracting(Tag::getValue)
			.noneMatch(value -> value.contains("127.0365"));
	}

	@Test
	void 오류_응답을_성공과_구분한다() {
		assertThatThrownBy(() -> client.get().uri("/limit").retrieve().toBodilessEntity())
			.isInstanceOf(RestClientException.class);

		Timer timer = meters.get("http.client.requests").tag("outcome", "CLIENT_ERROR").timer();
		assertThat(timer.count()).isEqualTo(1);
		assertThat(timer.getId().getTag("status")).isEqualTo("400");
	}

	@Test
	void 응답을_받지_못한_호출도_기록한다() {
		server.stop(0);

		assertThatThrownBy(() -> client.get().uri("/ok").retrieve().toBodilessEntity())
			.isInstanceOf(RestClientException.class);

		assertThat(meters.get("http.client.requests").tag("outcome", "UNKNOWN").timer().count()).isEqualTo(1);
	}

	private void respond(String path, int status) {
		server.createContext(path, exchange -> {
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
		});
	}
}
