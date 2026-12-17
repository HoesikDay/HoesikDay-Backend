package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.config.CacheConfig;
import com.hoesikday.backend.route.client.KakaoTransitClient;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.dto.RouteDirection;
import com.hoesikday.backend.route.dto.RoutesResponse;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.route.service.RouteEndpointReader.Ends;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

/**
 * 확정 탭 가는 길: 회사 → 확정 장소, 확정 장소 → 내 집의 대중교통 경로 (카카오맵 대중교통 경로 조회).
 * <p>
 * 백엔드가 카카오를 대신 부른다: 집 좌표는 본인만 보는 정보라 브라우저로 내보내지 않고, REST API 키를 프론트에 두면
 * 다른 사람이 무료 한도(하루 1,000건)를 써 버릴 수 있다.
 * <p>
 * 같은 출발·도착 좌표의 경로는 캐시({@link CacheConfig#TRANSIT_ROUTE}, 10분)에서 다시 쓴다. 같은 회사에서 같은 식당으로 가는
 * 여러 명, 화면을 여러 번 여는 한 사람이 카카오를 한 번만 부른다. 이 서비스에는 트랜잭션을 걸지 않는다 ({@link RouteEndpointReader}).
 */
@Service
public class RouteService {

	private static final String MAP_LINK = "https://map.kakao.com/link/by/traffic/";

	private final RouteEndpointReader endpointReader;
	private final KakaoTransitClient kakaoTransitClient;
	private final Cache routeCache;

	public RouteService(RouteEndpointReader endpointReader, KakaoTransitClient kakaoTransitClient,
		CacheManager cacheManager) {
		this.endpointReader = endpointReader;
		this.kakaoTransitClient = kakaoTransitClient;
		this.routeCache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.TRANSIT_ROUTE),
			CacheConfig.TRANSIT_ROUTE + " 캐시가 없습니다.");
	}

	/**
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 * @throws RouteException 확정 전 409, 집 정보 없음·위치 모름 400, 카카오 장애 503
	 */
	public RoutesResponse getRoutes(Long userId, Long roomId, RouteDirection direction) {
		Ends ends = endpointReader.read(userId, roomId, direction);
		CachedRoutes routes = cachedRoutes(ends.from(), ends.to());
		return new RoutesResponse(mapUrl(ends), routes.routes());
	}

	/**
	 * {@link Cache#get(Object, java.util.concurrent.Callable)}: 같은 키는 동시에 와도 한 번만 부르고, 부르다 예외가 나면
	 * 캐시에 넣지 않는다 (카카오 장애는 다음 요청에서 다시 부른다). 경로가 없다는 결과(빈 목록)는 정상 응답이라 넣는다.
	 * Caffeine·Redis 캐시가 모두 지원해 캐시를 옮겨도 이 코드는 그대로다 (좌표 캐시와 같은 방식).
	 */
	private CachedRoutes cachedRoutes(LatLng from, LatLng to) {
		try {
			return routeCache.get(cacheKey(from, to), () -> new CachedRoutes(
				TransitRouteAssembler.assemble(kakaoTransitClient.find(from, to), from, to)));
		} catch (Cache.ValueRetrievalException e) {
			// 계산 중 난 예외는 한 번 감싸서 온다. 원래 오류(503)로 돌려준다
			if (e.getCause() instanceof RouteException routeException) {
				throw routeException;
			}
			throw e;
		}
	}

	/** 소수 다섯째 자리(약 1m)까지: 같은 회사·식당 좌표면 같은 키 */
	static String cacheKey(LatLng from, LatLng to) {
		return String.format(Locale.ROOT, "%.5f,%.5f>%.5f,%.5f", from.latitude(), from.longitude(), to.latitude(),
			to.longitude());
	}

	/**
	 * 카카오맵 길찾기 링크 (출발·도착 이름과 좌표). 카카오 응답의 landingURL은 한글 이름이 깨져 와서 직접 만든다.
	 * 집에 가는 길 링크에는 내 집 좌표가 들어가지만, 이 응답은 본인에게만 간다.
	 */
	static String mapUrl(Ends ends) {
		return MAP_LINK + point(ends.fromName(), ends.from()) + "/" + point(ends.toName(), ends.to());
	}

	private static String point(String name, LatLng location) {
		// 링크 구분자(쉼표·슬래시)가 이름에 있으면 위치가 어긋나므로 이름 안의 문자는 모두 인코딩한다 (공백은 %20)
		String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
		return encoded + "," + location.latitude() + "," + location.longitude();
	}
}
