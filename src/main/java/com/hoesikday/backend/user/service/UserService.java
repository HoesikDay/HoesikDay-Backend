package com.hoesikday.backend.user.service;

import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.entity.DeviceToken;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.user.repository.DeviceTokenRepository;
import com.hoesikday.backend.user.repository.UserRepository;
import com.hoesikday.backend.user.token.DeviceTokens;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	/** device_tokens.user_agent 컬럼 길이 */
	private static final int USER_AGENT_MAX_LENGTH = 300;

	private final UserRepository userRepository;
	private final DeviceTokenRepository deviceTokenRepository;

	/**
	 * 새 사용자를 만들고 이 기기의 토큰을 발급한다.
	 *
	 * @param userAgent 브라우저 정보 (없으면 null, 길면 잘라서 저장)
	 * @return 사용자 ID와 토큰 원문 (원문은 저장하지 않는다)
	 */
	@Transactional
	public CreateUserResponse create(String name, String userAgent) {
		User user = userRepository.save(User.builder().name(name.strip()).build());

		String token = DeviceTokens.generate();
		deviceTokenRepository.save(DeviceToken.builder()
			.user(user)
			.tokenHash(DeviceTokens.hash(token))
			.userAgent(truncate(userAgent, USER_AGENT_MAX_LENGTH))
			.build());

		return new CreateUserResponse(user.getId(), token);
	}

	private static String truncate(String value, int maxLength) {
		if (value == null || value.length() <= maxLength) {
			return value;
		}
		return value.substring(0, maxLength);
	}
}
