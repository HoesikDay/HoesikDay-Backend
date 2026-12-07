package com.hoesikday.backend.global.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 기기 토큰 인증과 접근 규칙을 확인한다.
 * 내 정보 API가 아직 없어서, @CurrentUser로 사용자 ID를 돌려주는 테스트 전용 API로 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, DeviceTokenAuthenticationTest.WhoAmIController.class})
class DeviceTokenAuthenticationTest {

	private static final String WHO_AM_I = "/test/auth/who-am-i";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	private CreateUserResponse user;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users CASCADE");
		user = userService.create(new CreateUserRequest("박대리", null, null, null, null, null, null, null, null), "JUnit");
	}

	@Test
	void 발급받은_토큰으로_요청하면_그_사용자로_식별한다() throws Exception {
		whoAmI("Bearer " + user.token())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$").value(user.userId()));
	}

	@Test
	void 인증_방식_이름은_대소문자를_구분하지_않는다() throws Exception {
		whoAmI("bearer " + user.token()).andExpect(status().isOk());
	}

	@Test
	void 토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(get(WHO_AM_I))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON_401"))
			.andExpect(jsonPath("$.message").value("인증이 필요합니다."));
	}

	@Test
	void Bearer가_아닌_인증_방식은_토큰이_없는_것으로_본다() throws Exception {
		whoAmI("Basic " + user.token())
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.message").value("인증이 필요합니다."));
	}

	@Test
	void 없는_토큰은_401이고_토큰을_다시_받으라고_알려준다() throws Exception {
		whoAmI("Bearer no-such-token")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("COMMON_401"))
			.andExpect(jsonPath("$.message").value(JsonAuthenticationEntryPoint.INVALID_TOKEN_MESSAGE));
	}

	@Test
	void 무효화된_토큰은_401이다() throws Exception {
		jdbcTemplate.update("UPDATE device_tokens SET revoked_at = now()");

		whoAmI("Bearer " + user.token())
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.message").value(JsonAuthenticationEntryPoint.INVALID_TOKEN_MESSAGE));
	}

	@Test
	void 삭제된_사용자의_토큰은_401이다() throws Exception {
		jdbcTemplate.update("UPDATE users SET deleted_at = now()");

		whoAmI("Bearer " + user.token()).andExpect(status().isUnauthorized());
	}

	@Test
	void 인증_없이_열린_API는_토큰이_없거나_틀려도_쓸_수_있다() throws Exception {
		mockMvc.perform(get("/api/stations").param("query", "강남")).andExpect(status().isOk());
		mockMvc.perform(get("/api/stations").param("query", "강남").header(HttpHeaders.AUTHORIZATION, "Bearer wrong"))
			.andExpect(status().isOk());
		mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"김사원\"}"))
			.andExpect(status().isCreated());
		mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
	}

	@Test
	void 그_밖의_API와_없는_경로는_인증이_필요하다() throws Exception {
		mockMvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/no-such-path")).andExpect(status().isUnauthorized());
	}

	@Test
	void 처음_쓰면_마지막_사용_일시를_기록한다() throws Exception {
		assertThat(lastSeenAt()).isNull();

		whoAmI("Bearer " + user.token()).andExpect(status().isOk());

		assertThat(lastSeenAt()).isNotNull();
	}

	@Test
	void 마지막_사용_후_1시간이_지나지_않았으면_다시_기록하지_않는다() throws Exception {
		LocalDateTime recent = LocalDateTime.now().minusMinutes(30).withNano(0);
		setLastSeenAt(recent);

		whoAmI("Bearer " + user.token()).andExpect(status().isOk());

		assertThat(lastSeenAt()).isEqualTo(recent);
	}

	@Test
	void 마지막_사용_후_1시간이_지났으면_다시_기록한다() throws Exception {
		LocalDateTime old = LocalDateTime.now().minusHours(2).withNano(0);
		setLastSeenAt(old);

		whoAmI("Bearer " + user.token()).andExpect(status().isOk());

		assertThat(lastSeenAt()).isAfter(old.plusHours(1));
	}

	private ResultActions whoAmI(String authorization) throws Exception {
		return mockMvc.perform(get(WHO_AM_I).header(HttpHeaders.AUTHORIZATION, authorization));
	}

	private LocalDateTime lastSeenAt() {
		Timestamp value = jdbcTemplate.queryForObject("SELECT last_seen_at FROM device_tokens", Timestamp.class);
		return value == null ? null : value.toLocalDateTime();
	}

	private void setLastSeenAt(LocalDateTime value) {
		jdbcTemplate.update("UPDATE device_tokens SET last_seen_at = ?", Timestamp.valueOf(value));
	}

	@RestController
	static class WhoAmIController {

		@GetMapping(WHO_AM_I)
		Long whoAmI(@CurrentUser Long userId) {
			return userId;
		}
	}
}
