package com.hoesikday.backend.push.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.push.crypto.EcKeys;
import com.hoesikday.backend.user.dto.CreateUserRequest;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.service.UserService;
import java.security.interfaces.ECPublicKey;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PushControllerTest {

	private static final String P256DH = EcKeys.encodeBase64Url(EcKeys.encode((ECPublicKey) EcKeys.generate().getPublic()));
	private static final String AUTH = "tBHItJI5svbpez7KI4CCXg";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private UserService userService;

	private CreateUserResponse me;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE users CASCADE");
		me = createUser("박대리");
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE users CASCADE");
	}

	@Test
	void 공개키를_준다() throws Exception {
		mockMvc.perform(get("/api/push/public-key").header(HttpHeaders.AUTHORIZATION, "Bearer " + me.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.publicKey")
				.value("BD3VMaMIHE-kp__X49H9hAzXdLWaU4kM525-AwSQ86z2vVLAsKWV_UFBF8dlp-YmjAI50Vt0KIADduYPRBTZ9m8"));
	}

	@Test
	void 구독은_사용자마다_하나고_다시_보내면_새_값으로_바꾼다() throws Exception {
		subscribe(me, "https://fcm.googleapis.com/fcm/send/first", P256DH, AUTH).andExpect(status().isOk());
		subscribe(me, "https://updates.push.services.mozilla.com/wpush/v2/second", P256DH, AUTH)
			.andExpect(status().isOk());

		assertThat(subscriptions()).containsExactly(
			Map.of("user_id", me.userId(), "endpoint", "https://updates.push.services.mozilla.com/wpush/v2/second"));
	}

	@Test
	void 같은_브라우저_주소로_다른_사용자가_구독하면_이전_사용자의_구독은_지운다() throws Exception {
		CreateUserResponse newMe = createUser("박대리(새 토큰)");
		subscribe(me, "https://web.push.apple.com/same-browser", P256DH, AUTH).andExpect(status().isOk());
		subscribe(newMe, "https://web.push.apple.com/same-browser", P256DH, AUTH).andExpect(status().isOk());

		assertThat(subscriptions()).containsExactly(
			Map.of("user_id", newMe.userId(), "endpoint", "https://web.push.apple.com/same-browser"));
	}

	@Test
	void 지원하는_푸시_서버의_https_주소만_받는다() throws Exception {
		subscribe(me, "https://wns2-par02p.notify.windows.com/w/?token=abc", P256DH, AUTH).andExpect(status().isOk());

		for (String endpoint : List.of("http://fcm.googleapis.com/fcm/send/a", "https://fcm.googleapis.com:8443/a",
			"https://localhost:8080/actuator", "https://169.254.169.254/latest", "https://evil-fcm.googleapis.com.evil.com/a",
			"https://notify.windows.com.evil.com/a", "fcm.googleapis.com/a")) {
			subscribe(me, endpoint, P256DH, AUTH)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PUSH_400_2"));
		}
	}

	@Test
	void 키_형식이_틀리면_400() throws Exception {
		String endpoint = "https://fcm.googleapis.com/fcm/send/a";
		byte[] notOnCurve = EcKeys.decodeBase64Url(P256DH);
		notOnCurve[64] ^= 1;
		for (String[] keys : List.of(
			new String[] {"not-a-key", AUTH},
			new String[] {EcKeys.encodeBase64Url(notOnCurve), AUTH},
			new String[] {P256DH, "c2hvcnQ"},
			new String[] {"!!!", AUTH})) {
			subscribe(me, endpoint, keys[0], keys[1])
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PUSH_400_1"));
		}
		mockMvc.perform(put("/api/push/subscription").header(HttpHeaders.AUTHORIZATION, "Bearer " + me.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"endpoint\":\"" + endpoint + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMMON_400"));
		assertThat(subscriptions()).isEmpty();
	}

	@Test
	void 알림을_끄면_구독을_지우고_없어도_성공이다() throws Exception {
		subscribe(me, "https://fcm.googleapis.com/fcm/send/a", P256DH, AUTH).andExpect(status().isOk());

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(delete("/api/push/subscription").header(HttpHeaders.AUTHORIZATION, "Bearer " + me.token()))
				.andExpect(status().isOk());
		}
		assertThat(subscriptions()).isEmpty();
	}

	@Test
	void 토큰이_없으면_401() throws Exception {
		mockMvc.perform(get("/api/push/public-key")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/push/subscription")).andExpect(status().isUnauthorized());
	}

	private ResultActions subscribe(CreateUserResponse user, String endpoint, String p256dh, String auth)
		throws Exception {
		return mockMvc.perform(put("/api/push/subscription")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.token())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"endpoint":"%s","expirationTime":null,"keys":{"p256dh":"%s","auth":"%s"}}"""
				.formatted(endpoint, p256dh, auth)));
	}

	private List<Map<String, Object>> subscriptions() {
		return jdbcTemplate.queryForList("SELECT user_id, endpoint FROM push_subscriptions ORDER BY id");
	}

	private CreateUserResponse createUser(String name) {
		return userService.create(new CreateUserRequest(name, null, null, null, null, null, null, null, null),
			"JUnit");
	}
}
