package com.hoesikday.backend.vote.service;

import com.hoesikday.backend.global.geo.LatLng;
import com.hoesikday.backend.vote.dto.VenueTravelTimeResponse;
import java.util.List;

/**
 * 우리 추정 결과와 카카오 계산용 좌표 (DB 트랜잭션 밖으로 전달하는 값).
 * kakaoAllowed는 확정 전 회식만 true. 위치를 모르면 myOffice와 myHome은 null이고 attendingHomes에서 제외
 */
record TravelPlan(boolean kakaoAllowed, LatLng myOffice, LatLng myHome, List<LatLng> attendingHomes,
	List<Candidate> candidates) {

	TravelPlan {
		attendingHomes = List.copyOf(attendingHomes);
		candidates = List.copyOf(candidates);
	}

	/** estimate: 우리 추정 응답 (막차는 항상 이 값 사용), venue: 장소 좌표, 모르면 null */
	record Candidate(VenueTravelTimeResponse estimate, LatLng venue) {
	}
}
