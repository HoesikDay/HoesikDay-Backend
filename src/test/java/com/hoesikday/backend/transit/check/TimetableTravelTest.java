package com.hoesikday.backend.transit.check;

import static org.assertj.core.api.Assertions.assertThat;

import com.hoesikday.backend.transit.entity.DayType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TimetableTravelTest {

	private static final int TRANSFER_SECONDS = 4 * 60;

	/** 1 → 2 → 3 → 4 일반열차, 1 → 4 급행 (2·3 건너뜀). 4번 역과 5번 역은 같은 묶음 (다른 노선) */
	private static final List<TimetableTravel.Station> STATIONS = List.of(
		new TimetableTravel.Station(1, "A|SEOUL"),
		new TimetableTravel.Station(2, "B|SEOUL"),
		new TimetableTravel.Station(3, "C|SEOUL"),
		new TimetableTravel.Station(4, "D|SEOUL"),
		new TimetableTravel.Station(5, "D|SEOUL"),
		new TimetableTravel.Station(6, "E|SEOUL"));

	private static long[] connection(long trip, long from, int departure, long to, int arrival) {
		return new long[] {trip, from, departure, to, arrival};
	}

	@Test
	void 먼저_오는_일반열차보다_늦게_와도_빨리_닿는_급행을_탄다() {
		// 일반: 0초 출발 → 4번 역 1200초 도착. 급행: 120초 출발 → 4번 역 720초 도착
		TimetableTravel travel = new TimetableTravel(STATIONS, Map.of(DayType.WEEKDAY, List.of(
			connection(1, 1, 0, 2, 400),
			connection(1, 2, 400, 3, 800),
			connection(1, 3, 800, 4, 1200),
			connection(2, 1, 120, 4, 720))), TRANSFER_SECONDS);

		TimetableTravel.Average average = travel.averageMinutes(1, 4, DayType.WEEKDAY, 0, 1);

		assertThat(average.minutes()).hasValue(12.0);
		assertThat(average.count()).isEqualTo(1);
	}

	@Test
	void 역에_닿는_시각마다_기다리는_시간이_달라_평균을_낸다() {
		// 10분(600초)마다 오는 열차, 타면 5분
		TimetableTravel travel = new TimetableTravel(STATIONS, Map.of(DayType.WEEKDAY, List.of(
			connection(1, 1, 0, 2, 300),
			connection(2, 1, 600, 2, 900),
			connection(3, 1, 1200, 2, 1500))), TRANSFER_SECONDS);

		// 0분에 닿으면 0분 대기, 1분이면 9분 대기 … 9분이면 1분 대기 → 평균 대기 4.5분 + 5분
		TimetableTravel.Average average = travel.averageMinutes(1, 2, DayType.WEEKDAY, 0, 10);

		assertThat(average.minutes()).hasValue(9.5);
		assertThat(average.count()).isEqualTo(10);
	}

	@Test
	void 같은_묶음의_다른_노선으로_갈아탈_때는_환승_시간이_걸린다() {
		// 4번 역에 600초 도착. 5번 역(같은 묶음)에서 6번 역 가는 열차: 700초(환승 시간 전이라 못 탐), 900초
		TimetableTravel travel = new TimetableTravel(STATIONS, Map.of(DayType.WEEKDAY, List.of(
			connection(1, 1, 0, 4, 600),
			connection(2, 5, 700, 6, 1000),
			connection(3, 5, 900, 6, 1200))), TRANSFER_SECONDS);

		assertThat(travel.averageMinutes(1, 6, DayType.WEEKDAY, 0, 1).minutes()).hasValue(20.0);
	}

	@Test
	void 갈_수_없거나_막차가_끝났으면_빈_값이고_휴일_시각표가_없으면_평일을_쓴다() {
		TimetableTravel travel = new TimetableTravel(STATIONS, Map.of(DayType.WEEKDAY, List.of(
			connection(1, 1, 0, 2, 300))), TRANSFER_SECONDS);

		assertThat(travel.averageMinutes(1, 2, DayType.WEEKDAY, 60, 5).minutes()).isEmpty();
		assertThat(travel.averageMinutes(1, 6, DayType.WEEKDAY, 0, 5).minutes()).isEmpty();
		assertThat(travel.averageMinutes(1, 99, DayType.WEEKDAY, 0, 5).minutes()).isEmpty();
		assertThat(travel.averageMinutes(1, 2, DayType.HOLIDAY, 0, 1).minutes()).hasValue(5.0);
	}

	@Test
	void 같은_묶음이면_지하철을_탈_필요가_없다() {
		TimetableTravel travel = new TimetableTravel(STATIONS, Map.of(), TRANSFER_SECONDS);

		assertThat(travel.averageMinutes(4, 5, DayType.WEEKDAY, 0, 3).minutes()).hasValue(0.0);
	}
}
