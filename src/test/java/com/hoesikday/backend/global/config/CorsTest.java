package com.hoesikday.backend.global.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/** 브라우저가 다른 주소(프론트)에서 API를 부를 때 쓰는 CORS 응답을 확인한다. */
@SpringBootTest(properties = "cors.allowed-origins=http://localhost:3000, https://front.example.com")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CorsTest {

	private static final String FRONT = "http://localhost:3000";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 인증이_필요한_API도_사전_요청은_토큰_없이_통과한다() throws Exception {
		mockMvc.perform(options("/api/users/me")
				.header(HttpHeaders.ORIGIN, FRONT)
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type"))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONT))
			.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"))
			.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
	}

	@Test
	void 설정에_쉼표로_적은_주소를_모두_허용한다() throws Exception {
		mockMvc.perform(get("/api/stations").header(HttpHeaders.ORIGIN, "https://front.example.com"))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://front.example.com"));
	}

	@Test
	void 허용하지_않은_주소는_거절한다() throws Exception {
		mockMvc.perform(options("/api/users/me")
				.header(HttpHeaders.ORIGIN, "https://evil.example.com")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
			.andExpect(status().isForbidden())
			.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
	}

	@Test
	void 인증_실패_응답에도_CORS_헤더가_있어_프론트가_401을_읽을_수_있다() throws Exception {
		mockMvc.perform(get("/api/users/me").header(HttpHeaders.ORIGIN, FRONT))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONT));
	}
}
