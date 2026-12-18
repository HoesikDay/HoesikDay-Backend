package com.hoesikday.backend.route.service;

import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.dto.RouteDirection;
import com.hoesikday.backend.route.dto.RoutesResponse;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.route.service.KakaoTransitQuota.Use;
import com.hoesikday.backend.route.service.RouteEndpointReader.Ends;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 확정 탭 가는 길: 회사 → 확정 장소, 확정 장소 → 내 집의 대중교통 경로 (카카오맵 대중교통 경로 조회).
 * <p>
 * 백엔드가 카카오를 대신 부른다: 집 좌표는 본인만 보는 정보라 브라우저로 내보내지 않고, REST API 키를 프론트에 두면
 * 다른 사람이 무료 한도(하루 1,000건)를 써 버릴 수 있다.
 * <p>
 * 같은 출발·도착 좌표의 경로는 1시간 안에 받은 것이면 다시 쓴다 ({@link TransitRoutes}, 장소 탭 이동 시간과 같은 캐시).
 * 가는 길은 출발할 때·집에 갈 때 보는 화면이라 그 사이에 한 번씩 새로 받으면 된다. 새로 부를 때는 가는 길 몫의 하루 한도에서 센다.
 * 이 서비스에는 트랜잭션을 걸지 않는다 ({@link RouteEndpointReader}).
 */
@Service
@RequiredArgsConstructor
public class RouteService {

	/** 가는 길은 1시간 안에 받은 경로까지 쓴다 */
	static final Duration MAX_AGE = Duration.ofHours(1);

	private static final String MAP_LINK = "https://map.kakao.com/link/by/traffic/";

	private final RouteEndpointReader endpointReader;
	private final TransitRoutes transitRoutes;
	private final KakaoTransitQuota quota;

	/**
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 * @throws RouteException 확정 전·지난 회식 409, 집 정보 없음·위치 모름 400, 카카오 장애·오늘 한도 초과 503
	 */
	public RoutesResponse getRoutes(Long userId, Long roomId, RouteDirection direction) {
		Ends ends = endpointReader.read(userId, roomId, direction);
		CachedRoutes routes = routes(ends.from(), ends.to());
		return new RoutesResponse(mapUrl(ends), routes.routes());
	}

	private CachedRoutes routes(LatLng from, LatLng to) {
		Optional<CachedRoutes> cached = transitRoutes.cached(from, to, MAX_AGE);
		if (cached.isPresent()) {
			return cached.get();
		}
		if (!quota.tryAcquire(Use.ROUTE, 1)) {
			throw new RouteException(RouteErrorCode.ROUTE_UNAVAILABLE);
		}
		return transitRoutes.fetch(from, to, MAX_AGE);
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
