package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.service.CachedRoutes;
import com.hoesikday.backend.route.service.KakaoTransitQuota;
import com.hoesikday.backend.route.service.KakaoTransitQuota.Use;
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
 * 장소 탭 이동 시간을 카카오 대중교통 길찾기의 가장 빠른 경로로 계산한다 (회사에서, 내 귀가, 귀가 평균·최장).
 * <p>
 * #68 검증에서 우리 추정은 카카오 대비 ±7분 안이 67%였다 (버스·GTX-A·급행을 다루지 못한다). 사람들이 실제로 보는 숫자라 카카오로 바꾼다.
 * 호출 수는 후보 × (내 출발 회사 1 + 참석자 수)이고, 같은 출발·도착은 한 번만 부른다. 하루 안에 받은 결과는 다시 쓴다.
 * <p>
 * <b>전부 아니면 전무</b>: 한 화면에 필요한 경로 중 하나라도 못 받으면(오늘 한도 부족, 카카오 장애, 시간 초과) 빈 값을 돌려주고
 * 부르는 쪽은 모든 후보를 우리 추정으로 보여준다. 카카오 시간(걷기 포함)과 추정(지하철만)이 섞이면 후보끼리 비교가 틀어지기 때문이다.
 * 이미 받은 경로는 캐시에 남아 다음 요청에서 다시 쓴다.
 * <p>
 * 동시에 {@value #PARALLEL}건까지 부른다: 한 건에 1초 가까이 걸려 45건을 차례로 부르면 화면이 30초 넘게 멈춘다.
 * 스레드는 이 클래스가 따로 만든다 (Executor 빈을 등록하면 Spring Boot 기본 작업 스레드 설정이 꺼진다).
 */
@Slf4j
@Component
public class KakaoTravelTimes {

	/** 이동 시간은 하루 안에 받은 경로까지 쓴다 (캐시 만료와 같다) */
	static final Duration MAX_AGE = Duration.ofDays(1);

	/** 한 요청에서 기다리는 최대 시간. 넘으면 추정으로 보여주고, 하던 호출은 끝까지 해서 캐시에 넣는다 */
	static final Duration WAIT = Duration.ofSeconds(10);

	static final int PARALLEL = 8;

	/**
	 * 카카오가 대중교통 경로를 주지 않을 때(너무 가깝거나 근처에 정거장이 없음) 걸어서 갈 만한 거리면 걷는 시간으로 본다.
	 * 걷기는 직선거리 × 1.3을 분속 67m(시속 4km)로 나눈다 (#68 검증 도구와 같은 값).
	 */
	static final double WALK_ONLY_MAX_METERS = 2_000;
	private static final double WALK_DETOUR = 1.3;
	private static final double WALK_METERS_PER_MINUTE = 67;

	private final TransitRoutes transitRoutes;
	private final KakaoTransitQuota quota;
	private final ExecutorService executor;

	public KakaoTravelTimes(TransitRoutes transitRoutes, KakaoTransitQuota quota) {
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

	/**
	 * @return 후보별 이동 시간 (plan의 후보 순서). 하나라도 카카오로 계산하지 못하면 빈 값
	 */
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
		// 필요한 만큼 한꺼번에 확보한다: 모자라면 하나도 부르지 않는다 (일부만 받아도 추정으로 보여줘야 해서 한도만 쓴다)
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

	/** 빠진 경로를 동시에 부른다. 하나라도 실패하면 남은 호출은 하지 않는다 (어차피 추정으로 보여준다) */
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
						// 카카오 장애·한도 초과는 KakaoTransitClient가 이미 원인을 남겼다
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
			// 위치를 모르는 후보: 추정도 모두 null이다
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
		// 막차(우리 시각표)·택시비는 카카오와 상관없이 추정 값을 그대로 쓴다
		return new VenueTravelTimeResponse(estimate.candidateId(), fromOffice, myCommute, average, longest,
			commutes.size(), estimate.myLastTrain(), estimate.myTaxiFare());
	}

	/** 가장 빠른 경로의 분. 대중교통 경로가 없으면 걸어갈 만한 거리일 때 걷는 시간, 아니면 null */
	private static Integer minutes(Leg leg, Map<Leg, CachedRoutes> routes) {
		OptionalInt fastest = routes.get(leg).fastestMinutes();
		if (fastest.isPresent()) {
			return fastest.getAsInt();
		}
		double meters = leg.from().distanceMetersTo(leg.to().latitude(), leg.to().longitude());
		return meters <= WALK_ONLY_MAX_METERS ? (int) Math.round(meters * WALK_DETOUR / WALK_METERS_PER_MINUTE) : null;
	}
}
