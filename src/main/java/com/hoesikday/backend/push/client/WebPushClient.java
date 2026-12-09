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
 * 푸시 서버(브라우저 회사)에 알림 하나를 보낸다 (RFC 8030).
 * 본문은 구독한 브라우저만 풀 수 있게 암호화하고, VAPID로 보낸 서버를 증명한다.
 */
@Component
public class WebPushClient {

	private final RestClient webPushRestClient;
	private final WebPushProperties properties;
	private final Clock clock;
	/** 키가 없으면 null (보내지 않는다) */
	private final VapidSigner signer;

	public WebPushClient(RestClient webPushRestClient, WebPushProperties properties, Clock clock) {
		this.webPushRestClient = webPushRestClient;
		this.properties = properties;
		this.clock = clock;
		// 키가 잘못됐으면 서버가 뜰 때 바로 알 수 있게 여기서 읽는다
		this.signer = properties.enabled()
			? new VapidSigner(properties.publicKey(), properties.privateKey(), properties.subject())
			: null;
	}

	/**
	 * @return 푸시 서버의 HTTP 상태 코드 (201 성공, 404·410 만료된 구독)
	 * @throws org.springframework.web.client.ResourceAccessException 연결 실패·시간 초과
	 */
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
			// 4xx·5xx도 예외 없이 상태 코드로 돌려준다 (만료된 구독을 지우려면 404·410을 봐야 한다)
			.exchange((request, response) -> response.getStatusCode().value());
	}
}
