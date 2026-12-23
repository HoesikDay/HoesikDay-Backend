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
 * 잘못된 인코딩의 쿼리 파라미터가 500이 아닌 400인지 확인.
 * 디코딩은 Tomcat이 처리해 MockMvc로 재현되지 않으므로 실제 서버에 HTTP로 요청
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
