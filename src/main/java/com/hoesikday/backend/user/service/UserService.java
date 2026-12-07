package com.hoesikday.backend.user.service;

import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.transit.dto.StationSearchResponse;
import com.hoesikday.backend.transit.entity.SubwayStation;
import com.hoesikday.backend.transit.exception.TransitErrorCode;
import com.hoesikday.backend.transit.exception.TransitException;
import com.hoesikday.backend.transit.repository.SubwayStationRepository;
import com.hoesikday.backend.transit.service.StationService;
import com.hoesikday.backend.user.dto.CreateUserRequest;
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
	private final StationService stationService;

	/**
	 * 새 사용자를 내 정보와 함께 만들고 이 기기의 토큰을 발급한다.
	 * 없는 역이면 404이고 사용자도 만들지 않는다 (한 트랜잭션).
	 *
	 * @param userAgent 브라우저 정보 (없으면 null, 길면 잘라서 저장)
	 * @return 사용자 ID와 토큰 원문 (원문은 저장하지 않는다)
	 */
	@Transactional
	public CreateUserResponse create(CreateUserRequest request, String userAgent) {
		SubwayStation homeStation = findHomeStation(request.homeStationId());

		User user = User.builder().name(request.name().strip()).build();
		if (homeStation != null) {
			user.chooseHomeStation(homeStation);
		}
		user.updateProfile(
			request.name().strip(),
			Set.copyOf(requireNonNullElse(request.dietTags(), List.of())),
			blankToNull(request.dietNote()),
			requireNonNullElse(request.drinks(), true));
		userRepository.save(user);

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
	 * 내 정보에서 보낸 항목만 바꾼다. 보내지 않은 항목은 지금 값을 그대로 쓴다.
	 * 회사·술 여부는 다음 회식의 기본값만 바뀌고, 이미 참여한 회식(room_members)의 값은 그대로다.
	 */
	@Transactional
	public MyInfoResponse updateMyInfo(Long userId, UpdateMyInfoRequest request) {
		User user = findUser(userId);
		if (request.getHomeStationId() != null) {
			// null을 보냈으면 집을 지운다 (근처역·주소 어느 쪽이든)
			SubwayStation homeStation = findHomeStation(request.getHomeStationId().orElse(null));
			if (homeStation == null) {
				user.clearHome();
			} else {
				user.chooseHomeStation(homeStation);
			}
		}
		if (request.getOfficeRoadAddress() != null) {
			// 주소가 바뀌면 예전 좌표는 맞지 않으므로 비운다. 좌표 조회 연동 이슈에서 addressKey로 채운다
			user.changeOffice(request.getOfficeRoadAddress().strip(), null);
		}

		user.updateProfile(
			request.getName() == null ? user.getName() : request.getName().strip(),
			request.getDietTags() == null ? user.getDietTags() : Set.copyOf(request.getDietTags()),
			request.getDietNote() == null ? user.getDietNote() : blankToNull(request.getDietNote().orElse(null)),
			request.getDrinks() == null ? user.isDrinks() : request.getDrinks());
		return MyInfoResponse.of(user, homeStationOf(user.getHomeStation()));
	}

	/**
	 * 집 근처역으로 저장할 역. 같은 이름·같은 지역 묶음의 대표 역(가장 작은 ID)으로 바꿔, 역 검색의 stationId와 항상 같게 한다.
	 *
	 * @return 대표 역. stationId가 null이면 null
	 * @throws TransitException 없는 역
	 */
	private SubwayStation findHomeStation(Long stationId) {
		if (stationId == null) {
			return null;
		}
		return stationService.representativeOf(subwayStationRepository.findById(stationId)
			.orElseThrow(() -> new TransitException(TransitErrorCode.SUBWAY_STATION_NOT_FOUND)));
	}

	private User findUser(Long userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
	}

	/** 집 근처역을 역 검색 결과와 같은 형식(같은 이름·지역 묶음)으로. 근처역이 없으면 null */
	private StationSearchResponse homeStationOf(SubwayStation station) {
		return station == null ? null : StationSearchResponse.of(stationService.groupOf(station));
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
