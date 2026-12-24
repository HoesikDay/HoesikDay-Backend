package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.route.service.CachedRoutes;
import com.hoesikday.backend.route.service.KakaoQuota;
import com.hoesikday.backend.route.service.KakaoQuota.Use;
import com.hoesikday.backend.route.service.TransitRoutes;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 장소 탭 이동 시간을 카카오 대중교통의 가장 빠른 경로로 계산. 같은 출발·도착은 한 번만 호출하고 하루 동안 재사용.
 * 필요한 경로 중 하나라도 못 받으면 빈 값을 반환하고, 호출하는 쪽에서 모든 후보를 추정으로 표시
 * (걷기를 포함한 카카오 시간과 지하철만 계산한 추정이 섞이면 후보끼리 비교 불가).
 * Executor 빈을 등록하면 Spring Boot 기본 작업 스레드 설정이 꺼지므로 스레드는 직접 생성
 */
@Slf4j
@Component
public class KakaoTravelTimes {

	/** 받은 경로의 재사용 기간 (캐시 만료와 동일) */
	static final Duration MAX_AGE = Duration.ofDays(1);

	/** 한 요청의 최대 대기 시간. 넘으면 추정으로 표시하고, 진행 중인 호출은 끝까지 받아 캐시에 저장 */
	static final Duration WAIT = Duration.ofSeconds(10);

	static final int PARALLEL = 8;

	/**
	 * 대중교통 경로가 없을 때(너무 가깝거나 근처에 정거장이 없음) 걷는 시간으로 계산할 최대 거리.
	 * 걷는 시간 = 직선거리 × 1.3 ÷ 분속 67m (시속 4km)
	 */
	static final double WALK_ONLY_MAX_METERS = 2_000;
	private static final double WALK_DETOUR = 1.3;
	private static final double WALK_METERS_PER_MINUTE = 67;

	private final TransitRoutes transitRoutes;
	private final KakaoQuota quota;
	private final ExecutorService executor;

	public KakaoTravelTimes(TransitRoutes transitRoutes, KakaoQuota quota) {
		this.transitRoutes = transitRoutes;
		this.quota = quota;
		this.executor = Executors.newFixedThreadPool(PARALLEL,
			Thread.ofPlatform().name("kakao-travel-", 0).daemon().factory());
	}

	@PreDestroy
	void shutdown() {
		executor.shutdownNow();
	}

	private record Leg(LatLng from, LatLng to) {
	}

	/** plan의 후보 순서. 하나라도 카카오로 계산하지 못하면 빈 값 */
	Optional<List<VenueTravelTimeResponse>> calculate(TravelPlan plan) {
		Set<Leg> legs = new LinkedHashSet<>();
		for (TravelPlan.Candidate candidate : plan.candidates()) {
			legs.addAll(legsOf(plan, candidate.venue()));
		}

		Map<Leg, CachedRoutes> routes = new ConcurrentHashMap<>();
		List<Leg> missing = new ArrayList<>();
		for (Leg leg : legs) {
			transitRoutes.cached(leg.from(), leg.to(), MAX_AGE)
				.ifPresentOrElse(cached -> routes.put(leg, cached), () -> missing.add(leg));
		}
		// 일부만 받으면 한도만 쓰고 추정으로 표시해야 하므로, 필요한 만큼 한 번에 확보하지 못하면 호출하지 않음
		if (!quota.tryAcquire(Use.TRAVEL_TIME, missing.size())) {
			return Optional.empty();
		}
		if (!fetchAll(missing, routes)) {
			return Optional.empty();
		}
		return Optional.of(plan.candidates().stream()
			.map(candidate -> toResponse(plan, candidate, routes))
			.toList());
	}

	private static List<Leg> legsOf(TravelPlan plan, LatLng venue) {
		if (venue == null) {
			return List.of();
		}
		List<Leg> legs = new ArrayList<>();
		if (plan.myOffice() != null) {
			legs.add(new Leg(plan.myOffice(), venue));
		}
		if (plan.myHome() != null) {
			legs.add(new Leg(venue, plan.myHome()));
		}
		plan.attendingHomes().forEach(home -> legs.add(new Leg(venue, home)));
		return legs;
	}

	/** 빠진 경로를 동시에 호출, 하나라도 실패하면 남은 호출 생략 */
	private boolean fetchAll(List<Leg> missing, Map<Leg, CachedRoutes> routes) {
		if (missing.isEmpty()) {
			return true;
		}
		AtomicBoolean failed = new AtomicBoolean();
		try {
			CompletableFuture<?>[] futures = missing.stream()
				.map(leg -> CompletableFuture.runAsync(() -> {
					if (failed.get()) {
						return;
					}
					try {
						routes.put(leg, transitRoutes.fetch(leg.from(), leg.to(), MAX_AGE));
					} catch (RuntimeException e) {
						// 원인은 KakaoTransitClient에서 이미 기록
						failed.set(true);
					}
				}, executor))
				.toArray(CompletableFuture[]::new);
			CompletableFuture.allOf(futures).get(WAIT.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			log.warn("카카오 이동 시간 {}건을 {}초 안에 받지 못해 추정으로 보여줍니다.", missing.size(), WAIT.toSeconds());
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		} catch (ExecutionException | RuntimeException e) {
			log.warn("카카오 이동 시간 계산 실패: {}", e.getClass().getSimpleName());
			return false;
		}
		return !failed.get();
	}

	private static VenueTravelTimeResponse toResponse(TravelPlan plan, TravelPlan.Candidate candidate,
		Map<Leg, CachedRoutes> routes) {
		VenueTravelTimeResponse estimate = candidate.estimate();
		LatLng venue = candidate.venue();
		if (venue == null) {
			// 위치를 모르는 후보는 추정도 모두 null
			return estimate;
		}
		Integer fromOffice = plan.myOffice() == null ? null : minutes(new Leg(plan.myOffice(), venue), routes);
		Integer myCommute = plan.myHome() == null ? null : minutes(new Leg(venue, plan.myHome()), routes);
		List<Integer> commutes = plan.attendingHomes().stream()
			.map(home -> minutes(new Leg(venue, home), routes))
			.filter(Objects::nonNull)
			.toList();
		Integer average = commutes.isEmpty()
			? null
			: (int) Math.round(commutes.stream().mapToInt(Integer::intValue).average().orElseThrow());
		Integer longest = commutes.stream().max(Integer::compare).orElse(null);
		// 막차는 우리 시각표로 계산한 추정 값을 그대로 사용
		return new VenueTravelTimeResponse(estimate.candidateId(), fromOffice, myCommute, average, longest,
			commutes.size(), estimate.myLastTrain());
	}

	/** 가장 빠른 경로의 분. 대중교통 경로가 없으면 걸어갈 만한 거리일 때만 걷는 시간, 아니면 null */
	private static Integer minutes(Leg leg, Map<Leg, CachedRoutes> routes) {
		OptionalInt fastest = routes.get(leg).fastestMinutes();
		if (fastest.isPresent()) {
			return fastest.getAsInt();
		}
		double meters = leg.from().distanceMetersTo(leg.to());
		return meters <= WALK_ONLY_MAX_METERS ? (int) Math.round(meters * WALK_DETOUR / WALK_METERS_PER_MINUTE) : null;
	}
}
