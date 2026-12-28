package com.hoesikday.backend.push.client;

import com.hoesikday.backend.push.config.WebPushProperties;
import com.hoesikday.backend.push.crypto.EcKeys;
import com.hoesikday.backend.push.crypto.VapidSigner;
import com.hoesikday.backend.push.crypto.WebPushEncryption;
import java.net.URI;
import java.time.Clock;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 푸시 서버(브라우저 회사)에 알림 전송 (RFC 8030).
 * 본문은 구독한 브라우저만 풀 수 있게 암호화하고, 보낸 서버는 VAPID로 증명
 */
@Component
public class WebPushClient {

	private final RestClient webPushRestClient;
	private final WebPushProperties properties;
	private final Clock clock;
	/** 키가 없으면 null (전송 안 함) */
	private final VapidSigner signer;

	public WebPushClient(RestClient webPushRestClient, WebPushProperties properties, Clock clock) {
		this.webPushRestClient = webPushRestClient;
		this.properties = properties;
		this.clock = clock;
		// 잘못된 키를 서버 시작 시 바로 알 수 있도록 여기서 확인
		this.signer = properties.enabled()
			? new VapidSigner(properties.publicKey(), properties.privateKey(), properties.subject())
			: null;
	}

	/** 푸시 서버의 HTTP 상태 코드 반환 (201 성공, 404·410 만료된 구독) */
	public int send(PushTarget target, byte[] payload) {
		if (signer == null) {
			throw new IllegalStateException("VAPID 키가 없어 알림을 보낼 수 없습니다.");
		}
		URI endpoint = URI.create(target.endpoint());
		byte[] body = WebPushEncryption.encrypt(EcKeys.decodeBase64Url(target.p256dh()),
			EcKeys.decodeBase64Url(target.auth()), payload);
		return webPushRestClient.post()
			.uri(endpoint)
			.header(HttpHeaders.AUTHORIZATION, signer.authorization(endpoint, clock.instant()))
			.header("TTL", String.valueOf(properties.ttl().toSeconds()))
			.header(HttpHeaders.CONTENT_ENCODING, "aes128gcm")
			.contentType(MediaType.APPLICATION_OCTET_STREAM)
			.body(body)
			// 만료된 구독(404·410)을 확인할 수 있도록 4xx·5xx도 예외 없이 상태 코드로 반환
			.exchange((request, response) -> response.getStatusCode().value());
	}
}
