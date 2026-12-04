package com.hoesikday.backend.user.service;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.exception.TransitErrorCode;
import com.hoesikday.backend.transit.exception.TransitException;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.user.dto.CreateUserResponse;
import com.hoesikday.backend.user.dto.MyInfoResponse;
import com.hoesikday.backend.user.dto.UpdateMyInfoRequest;
import com.hoesikday.backend.user.entity.DeviceToken;
import com.hoesikday.backend.user.entity.User;
import com.hoesikday.backend.user.exception.UserErrorCode;
import com.hoesikday.backend.user.exception.UserException;
import com.hoesikday.backend.user.repository.DeviceTokenRepository;
import com.hoesikday.backend.user.repository.UserRepository;
import com.hoesikday.backend.user.token.DeviceTokens;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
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
	private final SubwayStationRepository subwayStationRepository;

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

	public MyInfoResponse getMyInfo(Long userId) {
		User user = findUser(userId);
		return MyInfoResponse.of(user, homeStationOf(user.getHomeStation()));
	}

	/**
	 * 내 정보를 한 번에 바꾼다.
	 * 집 근처역은 같은 이름·같은 지역 묶음의 대표 역(가장 작은 ID)으로 저장해, 역 검색의 stationId와 항상 같게 한다.
	 */
	@Transactional
	public MyInfoResponse updateMyInfo(Long userId, UpdateMyInfoRequest request) {
		User user = findUser(userId);
		SubwayStation homeStation = request.homeStationId() == null ? null : representativeOf(
			subwayStationRepository.findById(request.homeStationId())
				.orElseThrow(() -> new TransitException(TransitErrorCode.SUBWAY_STATION_NOT_FOUND)));

		user.updateProfile(request.name().strip(), homeStation, Set.copyOf(request.dietTags()),
			blankToNull(request.dietNote()), request.drinks());
		return MyInfoResponse.of(user, homeStationOf(homeStation));
	}

	private User findUser(Long userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
	}

	/** 집 근처역을 역 검색 결과와 같은 형식(같은 이름·지역 묶음)으로. 근처역이 없으면 null */
	private StationSearchResponse homeStationOf(SubwayStation station) {
		return station == null ? null : StationSearchResponse.of(stationGroupOf(station));
	}

	/** 같은 이름·지역 묶음의 대표 역 (가장 작은 ID, 역 검색의 stationId와 같다) */
	private SubwayStation representativeOf(SubwayStation station) {
		return stationGroupOf(station).stream()
			.min(Comparator.comparing(SubwayStation::getId))
			.orElse(station);
	}

	private List<SubwayStation> stationGroupOf(SubwayStation station) {
		return subwayStationRepository.findByNameAndRegion(station.getName(), station.getRegion());
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static String truncate(String value, int maxLength) {
		if (value == null || value.length() <= maxLength) {
			return value;
		}
		return value.substring(0, maxLength);
	}
}
