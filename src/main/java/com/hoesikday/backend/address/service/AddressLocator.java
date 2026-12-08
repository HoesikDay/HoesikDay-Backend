package com.hoesikday.backend.address.service;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.client.JusoCoordClient;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import com.hoesikday.backend.global.geo.CoordinateTransformer;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;

/**
 * 집·회사로 저장할 주소의 좌표를 찾는다.
 * <p>
 * 클라이언트가 보낸 좌표는 받지 않는다. 주소 검색 결과의 식별값(addressKey)만 받아 서버가 행안부에서 좌표를 직접 조회한다
 * (조작된 좌표로 이동 시간·막차가 틀리지 않게).
 * 화면이 미리 채운 주소(방장 회사, 내 정보 회사 등)를 그대로 보내면 이미 저장된 좌표를 다시 쓰고 행안부를 부르지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AddressLocator {

	private final JusoCoordClient jusoCoordClient;
	private final CoordinateTransformer coordinateTransformer;

	/**
	 * @param roadAddress 도로명 주소 (앞뒤 공백은 지운다)
	 * @param addressKey  주소 식별값
	 * @param reusable    이미 저장된 주소들 (null은 무시). 식별값이 같고 좌표가 있으면 그 좌표를 쓴다
	 * @throws AddressException 둘 중 하나만 옴·식별값 형식 틀림(400 ADDRESS_400_1), 좌표 없음(400 ADDRESS_400_2),
	 *                          행안부 장애(503 ADDRESS_503_2)
	 */
	public LocatedAddress locate(String roadAddress, String addressKey, LocatedAddress... reusable) {
		if (isBlank(roadAddress) || isBlank(addressKey)) {
			throw new AddressException(AddressErrorCode.ADDRESS_INCOMPLETE);
		}
		String road = roadAddress.strip();
		String key = addressKey.strip();
		BuildingKey buildingKey;
		try {
			buildingKey = BuildingKey.parse(key);
		} catch (IllegalArgumentException e) {
			throw new AddressException(AddressErrorCode.ADDRESS_INCOMPLETE);
		}

		Optional<LocatedAddress> known = Arrays.stream(reusable)
			.filter(Objects::nonNull)
			.filter(address -> address.canReuseFor(key))
			.findFirst();
		if (known.isPresent()) {
			return new LocatedAddress(road, key, known.get().location());
		}

		return new LocatedAddress(road, key, fetchLocation(buildingKey));
	}

	/**
	 * 주소 식별값만으로 좌표를 찾는다 (저장하지 않는 미리보기용). 행안부 좌표 API를 한 번 부른다.
	 *
	 * @throws AddressException 식별값이 없거나 형식 틀림(400 ADDRESS_400_3), 좌표 없음(400 ADDRESS_400_2),
	 *                          행안부 장애(503 ADDRESS_503_2)
	 */
	public Point locate(String addressKey) {
		if (isBlank(addressKey)) {
			throw new AddressException(AddressErrorCode.ADDRESS_KEY_INVALID);
		}
		BuildingKey buildingKey;
		try {
			buildingKey = BuildingKey.parse(addressKey.strip());
		} catch (IllegalArgumentException e) {
			throw new AddressException(AddressErrorCode.ADDRESS_KEY_INVALID);
		}
		return fetchLocation(buildingKey);
	}

	/** 행안부 좌표(UTM-K)를 WGS84로 바꿔 돌려준다 */
	private Point fetchLocation(BuildingKey buildingKey) {
		return jusoCoordClient.find(buildingKey)
			.map(coordinateTransformer::toWgs84)
			.orElseThrow(() -> new AddressException(AddressErrorCode.ADDRESS_NOT_LOCATABLE));
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
