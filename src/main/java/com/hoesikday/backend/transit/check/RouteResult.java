package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.transit.check.TravelEstimator.Estimate;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * 경로 하나의 우리 추정과 카카오 결과
 *
 * @param kakaoFastest 카카오 경로 중 가장 빠른 것 (버스 포함). 카카오 호출이 실패했거나 경로가 없으면 빈 값
 * @param kakaoSubway  지하철만 타는 카카오 경로 중 가장 빠른 것
 * @param kakaoError   카카오 호출 실패 이유 (성공이면 null)
 */
record RouteResult(CheckRoute route, Estimate estimate, Optional<KakaoBreakdown> kakaoFastest,
	Optional<KakaoBreakdown> kakaoSubway, String kakaoError) {

	OptionalDouble ours(TravelCheckReport.Method method) {
		return method == TravelCheckReport.Method.GRAPH ? estimate.graphTotal() : estimate.timetableTotal();
	}

	Optional<KakaoBreakdown> kakao(TravelCheckReport.Baseline baseline) {
		return baseline == TravelCheckReport.Baseline.FASTEST ? kakaoFastest : kakaoSubway;
	}

	/** 우리 - 카카오 (분). 둘 중 하나라도 없으면 빈 값 */
	OptionalDouble error(TravelCheckReport.Method method, TravelCheckReport.Baseline baseline) {
		OptionalDouble ours = ours(method);
		Optional<KakaoBreakdown> kakao = kakao(baseline);
		if (ours.isEmpty() || kakao.isEmpty()) {
			return OptionalDouble.empty();
		}
		return OptionalDouble.of(ours.getAsDouble() - kakao.get().total());
	}
}
