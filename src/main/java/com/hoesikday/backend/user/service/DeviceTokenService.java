package com.hoesikday.backend.user.service;

import com.hoesikday.backend.user.repository.DeviceTokenRepository;
import com.hoesikday.backend.user.token.DeviceTokens;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceTokenService {

	/** 마지막 사용 일시의 기록 간격 (요청마다 UPDATE 방지) */
	static final Duration LAST_SEEN_INTERVAL = Duration.ofHours(1);

	private final DeviceTokenRepository deviceTokenRepository;
	private final Clock clock;

	/** 토큰의 사용자 ID. 없거나 무효화된 토큰, 삭제된 사용자의 토큰이면 empty */
	@Transactional
	public Optional<Long> authenticate(String token) {
		return deviceTokenRepository.findActiveByTokenHash(DeviceTokens.hash(token))
			.map(deviceToken -> {
				deviceToken.markUsed(LocalDateTime.now(clock), LAST_SEEN_INTERVAL);
				return deviceToken.getUser().getId();
			});
	}
}
