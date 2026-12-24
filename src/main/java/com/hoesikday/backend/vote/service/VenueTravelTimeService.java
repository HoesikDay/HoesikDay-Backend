package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.vote.dto.TravelTimeSource;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import com.hoesikday.backend.vote.dto.VenueTravelTimesResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 확정 전에는 카카오 경로, 확정 후이거나 카카오로 계산하지 못하면 우리 추정 사용.
 * 사는 곳을 짐작할 수 없도록 다른 참석자의 개별 귀가 시간과 이름은 응답에서 제외.
 * 카카오를 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 미사용
 */
@Service
@RequiredArgsConstructor
public class VenueTravelTimeService {

	private final VenueTravelEstimator estimator;
	private final KakaoTravelTimes kakaoTravelTimes;

	public VenueTravelTimesResponse getTravelTimes(Long userId, Long roomId) {
		TravelPlan plan = estimator.plan(userId, roomId);
		List<VenueTravelTimeResponse> estimates = plan.candidates().stream()
			.map(TravelPlan.Candidate::estimate)
			.toList();
		if (!plan.kakaoAllowed() || plan.candidates().isEmpty()) {
			return new VenueTravelTimesResponse(TravelTimeSource.ESTIMATE, estimates);
		}
		return kakaoTravelTimes.calculate(plan)
			.map(kakao -> new VenueTravelTimesResponse(TravelTimeSource.KAKAO, kakao))
			.orElseGet(() -> new VenueTravelTimesResponse(TravelTimeSource.ESTIMATE, estimates));
	}
}
