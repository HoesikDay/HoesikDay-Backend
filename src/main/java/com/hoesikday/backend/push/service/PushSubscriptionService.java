package com.hoesikday.backend.push.service;

import com.hoesikday.backend.push.config.WebPushProperties;
import com.hoesikday.backend.push.crypto.EcKeys;
import com.hoesikday.backend.push.dto.PushPublicKeyResponse;
import com.hoesikday.backend.push.dto.PushSubscriptionRequest;
import com.hoesikday.backend.push.entity.PushSubscription;
import com.hoesikday.backend.push.exception.PushErrorCode;
import com.hoesikday.backend.push.exception.PushException;
import com.hoesikday.backend.push.repository.PushSubscriptionRepository;
import com.hoesikday.backend.user.repository.UserRepository;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PushSubscriptionService {

	/**
	 * 알림을 보낼 수 있는 푸시 서버 (브라우저 회사). 서버가 사용자가 보낸 주소로 요청을 보내므로,
	 * 아무 주소나 받으면 내부망 주소로 요청을 보내게 만들 수 있다(SSRF). 그래서 https와 이 호스트들만 받는다.
	 * 앞이 점이면 하위 도메인 모두.
	 */
	static final List<String> PUSH_SERVICE_HOSTS = List.of(
		"fcm.googleapis.com",               // Chrome, 삼성 인터넷 등 Chromium 계열 (안드로이드 포함)
		"updates.push.services.mozilla.com", // Firefox
		"web.push.apple.com",               // Safari (macOS, iOS 16.4+ 홈 화면에 추가한 웹앱)
		".notify.windows.com"               // Edge (Windows)
	);

	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final UserRepository userRepository;
	private final WebPushProperties properties;

	public PushPublicKeyResponse publicKey() {
		return new PushPublicKeyResponse(properties.enabled() ? properties.publicKey() : null);
	}

	/**
	 * 이 사용자의 구독을 저장한다. 이미 있으면 새 값으로 바꾼다 (사용자마다 하나).
	 * 같은 브라우저 주소가 다른 사용자에게 저장돼 있으면 그 구독은 지운다:
	 * 기기 토큰을 잃어 새 사용자가 된 브라우저에 이전 사용자의 알림이 가지 않게 한다.
	 *
	 * @throws PushException 지원하지 않는 푸시 서버면 400 {@code PUSH_400_2}, 키 형식이 틀리면 400 {@code PUSH_400_1}
	 */
	@Transactional
	public void subscribe(Long userId, PushSubscriptionRequest request) {
		String endpoint = request.endpoint().strip();
		requireSupportedEndpoint(endpoint);
		String p256dh = request.keys().p256dh().strip();
		String auth = request.keys().auth().strip();
		requireValidKeys(p256dh, auth);

		pushSubscriptionRepository.findByEndpoint(endpoint)
			.filter(existing -> !existing.getUser().getId().equals(userId))
			.ifPresent(existing -> {
				pushSubscriptionRepository.delete(existing);
				// 아래에서 같은 주소로 저장·수정하기 전에 DELETE를 먼저 보내 유니크 제약에 걸리지 않게 한다
				pushSubscriptionRepository.flush();
			});
		pushSubscriptionRepository.findByUserId(userId).ifPresentOrElse(
			mine -> mine.change(endpoint, p256dh, auth),
			() -> pushSubscriptionRepository.save(PushSubscription.builder()
				.user(userRepository.getReferenceById(userId))
				.endpoint(endpoint)
				.p256dh(p256dh)
				.auth(auth)
				.build()));
	}

	/** 이 사용자의 알림을 끈다. 구독이 없어도 성공으로 본다 */
	@Transactional
	public void unsubscribe(Long userId) {
		pushSubscriptionRepository.deleteByUserId(userId);
	}

	private static void requireSupportedEndpoint(String endpoint) {
		URI uri;
		try {
			uri = URI.create(endpoint);
		} catch (IllegalArgumentException e) {
			throw new PushException(PushErrorCode.INVALID_SUBSCRIPTION);
		}
		String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
		boolean supported = "https".equalsIgnoreCase(uri.getScheme()) && uri.getPort() == -1
			&& PUSH_SERVICE_HOSTS.stream().anyMatch(allowed -> allowed.startsWith(".")
			? host.endsWith(allowed)
			: host.equals(allowed));
		if (!supported) {
			throw new PushException(PushErrorCode.UNSUPPORTED_PUSH_SERVICE);
		}
	}

	private static void requireValidKeys(String p256dh, String auth) {
		try {
			// 곡선 위의 점인지까지 확인한다 (보낼 때 암호화가 실패하지 않게)
			EcKeys.publicKey(EcKeys.decodeBase64Url(p256dh));
			if (EcKeys.decodeBase64Url(auth).length != 16) {
				throw new PushException(PushErrorCode.INVALID_SUBSCRIPTION);
			}
		} catch (IllegalArgumentException e) {
			throw new PushException(PushErrorCode.INVALID_SUBSCRIPTION);
		}
	}
}
