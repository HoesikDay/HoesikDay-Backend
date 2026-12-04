package com.hoesikday.backend.user.service;

import com.hoesikday.backend.user.repository.DeviceTokenRepository;
import com.hoesikday.backend.user.token.DeviceTokens;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceTokenService {

	/** 마지막 사용 일시를 다시 기록하는 간격. 요청마다 UPDATE하지 않기 위해 둔다 */
	static final Duration LAST_SEEN_INTERVAL = Duration.ofHours(1);

	private final DeviceTokenRepository deviceTokenRepository;

	/**
	 * 토큰 원문으로 사용자를 찾는다.
	 *
	 * @return 사용자 ID. 없는 토큰, 무효화된 토큰, 삭제된 사용자의 토큰이면 empty
	 */
	@Transactional
	public Optional<Long> authenticate(String token) {
		return deviceTokenRepository.findActiveByTokenHash(DeviceTokens.hash(token))
			.map(deviceToken -> {
				deviceToken.markUsed(LocalDateTime.now(), LAST_SEEN_INTERVAL);
				return deviceToken.getUser().getId();
			});
	}
}
