package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.vote.dto.TravelTimeSource;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import com.hoesikday.backend.vote.dto.VenueTravelTimesResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 장소 후보별 이동 시간 (장소 탭의 회사에서 / 내 귀가 / 귀가 평균 / 최장)과 내 막차·택시비.
 * <ul>
 *   <li>확정 전: 카카오 대중교통 가장 빠른 경로 ({@link KakaoTravelTimes})</li>
 *   <li>확정 후(완료 포함): 우리 추정 ({@link VenueTravelEstimator}). 더 고를 일이 없어 카카오 한도를 쓰지 않는다</li>
 *   <li>카카오로 계산하지 못하면(오늘 한도 부족, 카카오 장애): 우리 추정</li>
 * </ul>
 * 다른 참석자의 개별 귀가 시간과 이름은 주지 않는다 (사는 곳을 짐작할 수 없게, 집 주소는 본인만 본다는 결정과 같은 이유).
 * 이 서비스에는 트랜잭션을 걸지 않는다: DB는 {@link VenueTravelEstimator}에서 다 읽고, 카카오는 그 뒤에 부른다.
 */
@Service
@RequiredArgsConstructor
public class VenueTravelTimeService {

	private final VenueTravelEstimator estimator;
	private final KakaoTravelTimes kakaoTravelTimes;

	/**
	 * @throws com.hoesikday.backend.room.exception.RoomException 참여 중이 아니면 404
	 */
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
