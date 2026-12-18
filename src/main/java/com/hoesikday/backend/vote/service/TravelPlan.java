package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import java.util.List;

/**
 * 장소 탭 이동 시간 계산 재료: 우리 추정 결과와, 카카오로 다시 계산할 때 쓸 좌표 (DB 트랜잭션 밖으로 넘기는 값).
 *
 * @param kakaoAllowed 카카오로 계산해도 되는지 (확정 전 회식만)
 * @param myOffice 내 출발 회사 좌표. 모르면 null
 * @param myHome 내 집 좌표 (근처역이면 그 역). 집 정보가 없으면 null
 * @param attendingHomes 참석 중인 멤버들의 집 좌표 (집 정보가 없는 사람은 빠진다. 나도 참석 중이면 들어 있다)
 * @param candidates 후보 (candidateId 순서)
 */
record TravelPlan(boolean kakaoAllowed, LatLng myOffice, LatLng myHome, List<LatLng> attendingHomes,
	List<Candidate> candidates) {

	TravelPlan {
		attendingHomes = List.copyOf(attendingHomes);
		candidates = List.copyOf(candidates);
	}

	/**
	 * @param estimate 우리 추정으로 계산한 응답 (막차·택시비는 카카오로 계산해도 이 값을 쓴다)
	 * @param venue 장소 좌표. 모르면 null
	 */
	record Candidate(VenueTravelTimeResponse estimate, LatLng venue) {
	}
}
