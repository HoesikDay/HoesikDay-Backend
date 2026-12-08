package com.hoesikday.backend.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * 잘못된 인코딩의 쿼리 파라미터가 500이 아니라 400으로 나오는지 확인한다 (#32).
 * <p>
 * 쿼리 파라미터 디코딩은 Tomcat이 하므로 MockMvc로는 재현되지 않는다. 실제 서버를 띄우고 HTTP로 보낸다.
 * 토큰 없이 부를 수 있고 외부 API를 부르지 않는 역 검색({@code GET /api/stations})으로 확인한다.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class InvalidEncodingTest {

	private final HttpClient client = HttpClient.newHttpClient();

	@LocalServerPort
	private int port;

	@Test
	void UTF_8이_아닌_쿼리_파라미터는_400이다() throws Exception {
		// CP949로 인코딩한 "강남"
		HttpResponse<String> response = get("/api/stations?query=%B0%AD%B3%B2");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body())
			.contains("\"code\":\"COMMON_400\"")
			.contains(GlobalExceptionHandler.INVALID_ENCODING_MESSAGE);
	}

	@Test
	void UTF_8_한글_쿼리_파라미터는_그대로_처리한다() throws Exception {
		// UTF-8로 인코딩한 "강남"
		HttpResponse<String> response = get("/api/stations?query=%EA%B0%95%EB%82%A8");

		assertThat(response.statusCode()).isEqualTo(200);
	}

	private HttpResponse<String> get(String pathAndQuery) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery)).GET().build();
		return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}
}
