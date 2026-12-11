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
 * 집·회사로 저장할 주소의 좌표를 찾는다.
 * <p>
 * 클라이언트가 보낸 좌표는 받지 않는다. 주소 검색 결과의 식별값(addressKey)만 받아 서버가 행안부에서 좌표를 직접 조회한다
 * (조작된 좌표로 이동 시간·막차가 틀리지 않게).
 * 화면이 미리 채운 주소(방장 회사, 내 정보 회사 등)를 그대로 보내면 이미 저장된 좌표를 다시 쓰고 행안부를 부르지 않는다.
 * <p>
 * 저장하지 않는 흐름(회식 만들기 단계 가게 검색, 가까운 역 미리보기)은 다시 쓸 좌표가 없어 같은 주소로 행안부를 거듭 부른다.
 * 그래서 찾은 좌표를 주소 식별값별로 캐시({@link CacheConfig#ADDRESS_COORD})에 둔다.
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

	/**
	 * 캐시에 있으면 그 좌표를, 없으면 행안부에서 찾아 캐시에 넣고 돌려준다.
	 * <p>
	 * {@code @Cacheable}을 쓰지 않는 이유: 같은 주소가 동시에 와도 한 번만 부르는 sync와, 좌표 없음을 넣지 않는 unless를
	 * 함께 쓸 수 없다. {@link Cache#get(Object, java.util.concurrent.Callable)}은 같은 키의 계산을 한 번만 하고,
	 * 계산 중 예외가 나면 아무것도 넣지 않는다. 그래서 좌표 없음(400)·행안부 장애(503)는 예외로 두면 캐시에 남지 않고
	 * 다음 요청에서 다시 부른다. 이 메서드는 Caffeine·Redis 캐시가 모두 지원해 캐시를 옮겨도 이 코드는 그대로다.
	 */
	private Point fetchLocation(BuildingKey buildingKey) {
		try {
			return coordCache.get(buildingKey.value(), () -> lookUp(buildingKey)).toPoint();
		} catch (Cache.ValueRetrievalException e) {
			// 계산 중 난 예외는 한 번 감싸서 온다. 원래 오류(400·503)로 돌려준다
			if (e.getCause() instanceof AddressException addressException) {
				throw addressException;
			}
			throw e;
		}
	}

	/** 행안부 좌표(UTM-K)를 WGS84로 바꾼다 (변환은 PostGIS라 DB 왕복도 한 번 있다. 캐시하면 둘 다 아낀다) */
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
