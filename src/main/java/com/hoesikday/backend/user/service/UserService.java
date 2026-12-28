package com.hoesikday.backend.user.service;

import static java.util.Objects.requireNonNullElse;

import com.hoesikday.backend.address.service.AddressLocator;
import com.hoesikday.backend.address.service.LocatedAddress;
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
import com.hoesikday.backend.user.event.MyInfoChangedEvent;
import com.hoesikday.backend.user.exception.UserErrorCode;
import com.hoesikday.backend.user.exception.UserException;
import com.hoesikday.backend.user.repository.DeviceTokenRepository;
import com.hoesikday.backend.user.repository.UserRepository;
import com.hoesikday.backend.user.token.DeviceTokens;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	/** device_tokens.user_agent의 컬럼 길이 */
	private static final int USER_AGENT_MAX_LENGTH = 300;

	private final UserRepository userRepository;
	private final DeviceTokenRepository deviceTokenRepository;
	private final SubwayStationRepository subwayStationRepository;
	private final StationService stationService;
	private final AddressLocator addressLocator;
	private final ApplicationEventPublisher eventPublisher;

	/** 사용자 생성과 기기 토큰 발급. 토큰 원문은 이 응답에만 포함 */
	@Transactional
	public CreateUserResponse create(CreateUserRequest request, String userAgent) {
		// 역·좌표 조회 실패 시 아무것도 저장하지 않도록 먼저 확인
		SubwayStation homeStation = findHomeStation(request.homeStationId());
		LocatedAddress homeAddress = locateIfSent(request.homeRoadAddress(), request.homeAddressKey());
		if (homeStation != null && homeAddress != null) {
			throw new UserException(UserErrorCode.HOME_CONFLICT);
		}
		LocatedAddress office = locateIfSent(request.officeRoadAddress(), request.officeAddressKey());

		User user = User.builder().name(request.name().strip()).build();
		if (homeStation != null) {
			user.chooseHomeStation(homeStation);
		}
		if (homeAddress != null) {
			user.chooseHomeAddress(homeAddress);
		}
		if (office != null) {
			user.changeOffice(office);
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
		return myInfoOf(findUser(userId));
	}

	/** 보낸 항목만 변경. 회사·술 여부는 다음 회식의 기본값만 바뀌고, 이미 참여한 회식의 값은 유지 */
	@Transactional
	public MyInfoResponse updateMyInfo(Long userId, UpdateMyInfoRequest request) {
		User user = findUser(userId);
		LocatedAddress homeAddress = locateIfSent(request.getHomeRoadAddress(), request.getHomeAddressKey(),
			user.homeAddress(), user.office());
		if (homeAddress != null && request.getHomeStationId() != null) {
			throw new UserException(UserErrorCode.HOME_CONFLICT);
		}
		LocatedAddress office = locateIfSent(request.getOfficeRoadAddress(), request.getOfficeAddressKey(),
			user.office(), user.homeAddress());

		if (homeAddress != null) {
			user.chooseHomeAddress(homeAddress);
		}
		if (request.getHomeStationId() != null) {
			// null이면 근처역·주소 상관없이 집 삭제
			SubwayStation homeStation = findHomeStation(request.getHomeStationId().orElse(null));
			if (homeStation == null) {
				user.clearHome();
			} else {
				user.chooseHomeStation(homeStation);
			}
		}
		if (office != null) {
			user.changeOffice(office);
		}

		user.updateProfile(
			request.getName() == null ? user.getName() : request.getName().strip(),
			request.getDietTags() == null ? user.getDietTags() : Set.copyOf(request.getDietTags()),
			request.getDietNote() == null ? user.getDietNote() : blankToNull(request.getDietNote().orElse(null)),
			request.getDrinks() == null ? user.isDrinks() : request.getDrinks());
		eventPublisher.publishEvent(new MyInfoChangedEvent(userId));
		return myInfoOf(user);
	}

	/** 둘 다 없으면 null, 하나만 보냈으면 400 */
	private LocatedAddress locateIfSent(String roadAddress, String addressKey, LocatedAddress... reusable) {
		if (roadAddress == null && addressKey == null) {
			return null;
		}
		return addressLocator.locate(roadAddress, addressKey, reusable);
	}

	/** 집 주소의 가까운 역은 역 데이터가 바뀌어도 맞도록 저장 없이 조회할 때 계산 */
	private MyInfoResponse myInfoOf(User user) {
		StationSearchResponse nearest = user.getHomeLocation() == null ? null
			: stationService.findNearest(user.getHomeLocation()).map(this::homeStationOf).orElse(null);
		return MyInfoResponse.of(user, homeStationOf(user.getHomeStation()), nearest);
	}

	/** 역 검색의 stationId와 같도록 역 묶음(이름·지역이 같은 역)의 대표 역으로 변환 */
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
