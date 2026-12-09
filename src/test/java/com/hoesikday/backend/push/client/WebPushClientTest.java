package com.hoesikday.backend.push.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.push.config.WebPushConfig;
import com.hoesikday.backend.push.config.WebPushProperties;
import com.hoesikday.backend.push.crypto.EcKeys;
import com.hoesikday.backend.push.crypto.WebPushDecryption;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 가짜 푸시 서버(JDK HttpServer)로 요청 형식(RFC 8030·8291·8292)을 확인한다 */
class WebPushClientTest {

	private static final byte[] AUTH = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

	private HttpServer server;
	private final AtomicInteger responseStatus = new AtomicInteger(201);
	private final AtomicReference<com.sun.net.httpserver.Headers> receivedHeaders = new AtomicReference<>();
	private final AtomicReference<byte[]> receivedBody = new AtomicReference<>();
	private String vapidPublicKey;
	private WebPushClient client;

	@BeforeEach
	void setUp() throws Exception {
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/push/", exchange -> {
			receivedHeaders.set(exchange.getRequestHeaders());
			receivedBody.set(exchange.getRequestBody().readAllBytes());
			exchange.sendResponseHeaders(responseStatus.get(), -1);
			exchange.close();
		});
		server.start();

		KeyPair vapid = EcKeys.generate();
		vapidPublicKey = EcKeys.encodeBase64Url(EcKeys.encode((ECPublicKey) vapid.getPublic()));
		WebPushProperties properties = new WebPushProperties(vapidPublicKey,
			EcKeys.encodeBase64Url(EcKeys.encode((ECPrivateKey) vapid.getPrivate())), "mailto:test@example.com",
			Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofHours(24));
		client = new WebPushClient(new WebPushConfig().webPushRestClient(properties), properties, Clock.systemUTC());
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	@Test
	void 암호화한_본문과_VAPID_헤더를_보내고_브라우저는_본문을_풀_수_있다() throws Exception {
		KeyPair browser = EcKeys.generate();
		PushTarget target = new PushTarget(endpoint(),
			EcKeys.encodeBase64Url(EcKeys.encode((ECPublicKey) browser.getPublic())), EcKeys.encodeBase64Url(AUTH));
		byte[] payload = "{\"title\":\"송년회 확정\"}".getBytes(StandardCharsets.UTF_8);

		int status = client.send(target, payload);

		assertThat(status).isEqualTo(201);
		com.sun.net.httpserver.Headers headers = receivedHeaders.get();
		assertThat(headers.getFirst("Content-Encoding")).isEqualTo("aes128gcm");
		assertThat(headers.getFirst("Content-Type")).isEqualTo("application/octet-stream");
		assertThat(headers.getFirst("TTL")).isEqualTo("86400");
		assertThat(headers.getFirst("Authorization")).startsWith("vapid t=").endsWith(", k=" + vapidPublicKey);
		assertThat(WebPushDecryption.decrypt(receivedBody.get(), browser, AUTH)).isEqualTo(payload);
	}

	@Test
	void 푸시_서버의_오류_상태도_예외_없이_돌려준다() {
		responseStatus.set(410);
		KeyPair browser = EcKeys.generate();
		PushTarget target = new PushTarget(endpoint(),
			EcKeys.encodeBase64Url(EcKeys.encode((ECPublicKey) browser.getPublic())), EcKeys.encodeBase64Url(AUTH));

		assertThat(client.send(target, new byte[] {'{', '}'})).isEqualTo(410);
	}

	private String endpoint() {
		return "http://localhost:" + server.getAddress().getPort() + "/push/abc";
	}
}
