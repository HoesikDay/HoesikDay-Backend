package com.hoesikday.backend.route.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** 카카오모빌리티 미래 운행 정보 길찾기 응답에서 쓰는 부분 (실제 응답 기준). 거리는 m, 시간은 초, 요금은 원 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KakaoFutureDirectionsResponse(List<Route> routes) {

	/** resultCode: 0이면 성공, 출발지·도착지가 너무 가깝거나 길이 없으면 다른 값 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Route(@JsonProperty("result_code") Integer resultCode,
		@JsonProperty("result_msg") String resultMessage, Summary summary) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Summary(Fare fare, Integer distance, Integer duration) {
	}

	/** taxi: 택시 요금 (심야 할증 제외), toll: 통행료 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Fare(Integer taxi, Integer toll) {
	}
}
