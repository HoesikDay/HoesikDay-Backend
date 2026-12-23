package com.hoesikday.backend.address.service;

import com.hoesikday.backend.address.client.BuildingKey;
import com.hoesikday.backend.address.client.JusoCoordClient;
import com.hoesikday.backend.address.exception.AddressErrorCode;
import com.hoesikday.backend.address.exception.AddressException;
import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.global.geo.CoordinateTransformer;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import org.locationtech.jts.geom.Point;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

/**
 * 주소 식별값(addressKey)으로 좌표 조회.
 * 조작된 좌표를 막기 위해 클라이언트 좌표는 받지 않고 서버가 행안부에서 직접 조회
 */
@Service
public class AddressLocator {

	private final JusoCoordClient jusoCoordClient;
	private final CoordinateTransformer coordinateTransformer;
	private final Cache coordCache;

	public AddressLocator(JusoCoordClient jusoCoordClient, CoordinateTransformer coordinateTransformer,
		CacheManager cacheManager) {
		this.jusoCoordClient = jusoCoordClient;
		this.coordinateTransformer = coordinateTransformer;
		this.coordCache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.ADDRESS_COORD),
			"spring.cache.cache-names에 " + CacheConfig.ADDRESS_COORD + "가 없습니다.");
	}

	/** reusable(이미 저장된 주소) 중 식별값이 같고 좌표가 있으면 행안부 호출 없이 재사용 */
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

	/** 저장하지 않는 미리보기용 좌표 조회 */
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

	/**
	 * @Cacheable은 동시 요청을 한 번만 처리하는 sync와 좌표 없음을 제외하는 unless를 함께 쓸 수 없어 미사용.
	 * Cache.get은 같은 키를 한 번만 계산하고, 예외(좌표 없음, 행안부 장애)가 나면 저장하지 않음
	 */
	private Point fetchLocation(BuildingKey buildingKey) {
		try {
			return coordCache.get(buildingKey.value(), () -> lookUp(buildingKey)).toPoint();
		} catch (Cache.ValueRetrievalException e) {
			// 캐시가 감싼 예외에서 원래 오류(400·503)를 꺼내 전달
			if (e.getCause() instanceof AddressException addressException) {
				throw addressException;
			}
			throw e;
		}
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
