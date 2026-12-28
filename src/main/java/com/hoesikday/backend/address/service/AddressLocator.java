package com.hoesikday.backend.address.service;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.client.JusoCoordClient;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import com.hoesikday.backend.global.cache.SafeCache;
import com.hoesikday.backend.global.cache.SafeCaches;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.geo.CoordinateTransformer;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;

/**
 * 주소 식별값(addressKey)으로 좌표 조회.
 * 조작된 좌표를 막기 위해 클라이언트 좌표는 받지 않고 서버가 행안부에서 직접 조회
 */
@Service
public class AddressLocator {

	private final JusoCoordClient jusoCoordClient;
	private final CoordinateTransformer coordinateTransformer;
	private final SafeCache<CachedLocation> coordCache;

	public AddressLocator(JusoCoordClient jusoCoordClient, CoordinateTransformer coordinateTransformer,
		SafeCaches caches) {
		this.jusoCoordClient = jusoCoordClient;
		this.coordinateTransformer = coordinateTransformer;
		this.coordCache = caches.get(CacheConfig.ADDRESS_COORD, CachedLocation.class);
	}

	/** reusable(이미 저장된 주소) 중 식별값이 같고 좌표가 있으면 행안부 호출 없이 재사용 */
	public LocatedAddress locate(String roadAddress, String addressKey, LocatedAddress... reusable) {
		if (isBlank(roadAddress)) {
			throw new AddressException(AddressErrorCode.ADDRESS_INCOMPLETE);
		}
		BuildingKey buildingKey = parseKey(addressKey, AddressErrorCode.ADDRESS_INCOMPLETE);
		String road = roadAddress.strip();
		String key = addressKey.strip();

		Optional<LocatedAddress> known = Arrays.stream(reusable)
			.filter(Objects::nonNull)
			.filter(address -> address.canReuseFor(key))
			.findFirst();
		if (known.isPresent()) {
			return new LocatedAddress(road, key, known.get().location());
		}

		return new LocatedAddress(road, key, fetchLocation(buildingKey));
	}

	/** 저장하지 않는 미리보기용 좌표 조회 */
	public Point locate(String addressKey) {
		return fetchLocation(parseKey(addressKey, AddressErrorCode.ADDRESS_KEY_INVALID));
	}

	/** 비어 있거나 형식이 틀리면 errorCode로 예외 발생 */
	private static BuildingKey parseKey(String addressKey, AddressErrorCode errorCode) {
		if (isBlank(addressKey)) {
			throw new AddressException(errorCode);
		}
		try {
			return BuildingKey.parse(addressKey.strip());
		} catch (IllegalArgumentException e) {
			throw new AddressException(errorCode);
		}
	}

	/** 예외(좌표 없음, 행안부 장애)가 나면 저장하지 않음 */
	private Point fetchLocation(BuildingKey buildingKey) {
		return coordCache.getOrLoad(buildingKey.value(), () -> lookUp(buildingKey)).toPoint();
	}

	private CachedLocation lookUp(BuildingKey buildingKey) {
		Point location = jusoCoordClient.find(buildingKey)
			.map(coordinateTransformer::toWgs84)
			.orElseThrow(() -> new AddressException(AddressErrorCode.ADDRESS_NOT_LOCATABLE));
		return CachedLocation.of(location);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
