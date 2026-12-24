package com.hoesikday.backend.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** 상태·지표를 관리용 포트에서만 조회할 수 있는지 실제 포트로 확인. 지표 수집은 테스트에서 기본으로 꺼져 있어 활성화 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
	"management.prometheus.metrics.export.enabled=true", "spring.cache.type=caffeine"})
@Import(TestcontainersConfiguration.class)
class ActuatorTest {

	private final HttpClient httpClient = HttpClient.newHttpClient();

	@LocalServerPort
	private int apiPort;

	@LocalManagementPort
	private int managementPort;

	@Test
	void 관리용_포트에서_서버_상태를_조회한다() throws Exception {
		HttpResponse<String> response = get(managementPort, "/actuator/health");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"status\":\"UP\"");
	}

	@Test
	void 관리용_포트에서_API_응답_시간과_DB와_캐시와_카카오_한도_지표를_조회한다() throws Exception {
		get(apiPort, "/api/stations?query=강남");

		HttpResponse<String> response = get(managementPort, "/actuator/prometheus");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body())
			.contains("http_server_requests_seconds_bucket", "uri=\"/api/stations\"")
			.contains("hikaricp_connections_active")
			.contains("cache_gets_total{cache=\"address-coord\"", "cache_gets_total{cache=\"transit-route\"",
				"cache_gets_total{cache=\"taxi-fare\"")
			.contains("hoesikday_kakao_quota_used{use=\"TRAVEL_TIME\"}", "hoesikday_kakao_quota_limit{use=\"ROUTE\"}");
	}

	@Test
	void API_포트에서는_상태와_지표를_조회할_수_없다() throws Exception {
		assertThat(get(apiPort, "/actuator/health").statusCode()).isEqualTo(401);
		assertThat(get(apiPort, "/actuator/prometheus").statusCode()).isEqualTo(401);
	}

	@Test
	void 허용하지_않은_엔드포인트는_관리용_포트에도_없다() throws Exception {
		assertThat(get(managementPort, "/actuator/env").statusCode()).isNotEqualTo(200);
		assertThat(get(managementPort, "/actuator/heapdump").statusCode()).isNotEqualTo(200);
	}

	private HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
		URI uri = URI.create(URI.create("http://localhost:" + port + path).toASCIIString());
		return httpClient.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
	}
}
