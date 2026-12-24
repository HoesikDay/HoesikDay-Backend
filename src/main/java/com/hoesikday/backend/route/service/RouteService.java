package com.hoesikday.backend.route.service;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.dto.RouteDirection;
import com.hoesikday.backend.route.dto.RoutesResponse;
import com.hoesikday.backend.route.dto.TaxiFareResponse;
import com.hoesikday.backend.route.dto.TaxiFareSource;
import com.hoesikday.backend.route.exception.RouteErrorCode;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.route.service.KakaoQuota.Use;
import com.hoesikday.backend.route.service.RouteEndpointReader.Ends;
import com.hoesikday.backend.transit.service.TaxiFare;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 확정 탭 가는 길: 회사 → 확정 장소, 확정 장소 → 내 집의 대중교통 경로와 택시비.
 * 집 좌표와 REST API 키가 브라우저에 노출되지 않도록 백엔드에서 카카오 호출.
 * 택시비는 회식이 끝나는 시각 기준이며, 카카오로 받지 못하면 직선거리로 추정.
 * 카카오를 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 미사용
 */
@Service
@RequiredArgsConstructor
public class RouteService {

	/** 받은 경로의 재사용 기간 */
	static final Duration MAX_AGE = Duration.ofHours(1);

	private static final String MAP_LINK = "https://map.kakao.com/link/by/traffic/";

	private final RouteEndpointReader endpointReader;
	private final TransitRoutes transitRoutes;
	private final KakaoQuota quota;
	private final KakaoTaxiFares kakaoTaxiFares;
	private final KakaoResultMetrics resultMetrics;
	private final Clock clock;

	public RoutesResponse getRoutes(Long userId, Long roomId, RouteDirection direction) {
		Ends ends = endpointReader.read(userId, roomId, direction);
		CachedRoutes routes = routes(ends.from(), ends.to());
		TaxiFareResponse taxi = direction == RouteDirection.HOME ? taxi(ends) : null;
		return new RoutesResponse(mapUrl(ends), routes.routes(), taxi);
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

	/** 카카오모빌리티는 현재보다 뒤 시각만 받으므로, 끝나는 시각이 1분도 안 남았으면 미리 받아 둔 요금만 사용 */
	private TaxiFareResponse taxi(Ends ends) {
		LocalDateTime departure = ends.homeDeparture();
		LocalTime boarding = departure == null ? null : departure.toLocalTime();
		if (departure != null && departure.isAfter(LocalDateTime.now(clock).plusMinutes(1))) {
			try {
				int fare = kakaoTaxiFares.fare(ends.from(), ends.to(), departure);
				resultMetrics.kakao(Use.TAXI_FARE);
				return new TaxiFareResponse(TaxiFare.withSurcharge(fare, boarding), TaxiFareSource.KAKAO);
			} catch (RouteException ignored) {
				// 택시비를 못 받아도 가는 길은 응답. 원인은 클라이언트·한도 카운터에서 이미 기록
				resultMetrics.estimate(Use.TAXI_FARE);
			}
		} else if (departure != null) {
			Optional<Integer> cached = kakaoTaxiFares.cached(ends.from(), ends.to(), departure);
			if (cached.isPresent()) {
				return new TaxiFareResponse(TaxiFare.withSurcharge(cached.get(), boarding), TaxiFareSource.KAKAO);
			}
		}
		double meters = ends.from().distanceMetersTo(ends.to());
		return new TaxiFareResponse(TaxiFare.estimate(meters, boarding), TaxiFareSource.ESTIMATE);
	}

	/**
	 * 카카오맵 길찾기 링크. 카카오 응답의 landingURL은 한글 이름이 깨져 직접 생성.
	 * 내 집 좌표가 들어가지만 본인에게만 응답
	 */
	static String mapUrl(Ends ends) {
		return MAP_LINK + point(ends.fromName(), ends.from()) + "/" + point(ends.toName(), ends.to());
	}

	private static String point(String name, LatLng location) {
		// 이름에 링크 구분자(쉼표·슬래시)가 있으면 위치가 어긋나므로 모두 인코딩 (공백은 %20)
		String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
		return encoded + "," + location.latitude() + "," + location.longitude();
	}
}
