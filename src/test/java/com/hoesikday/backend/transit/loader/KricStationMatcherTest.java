package com.hoesikday.backend.transit.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hoesikday.backend.transit.kric.KricRouteStation;
import com.hoesikday.backend.transit.loader.KricStationMatcher.StationRow;
import com.hoesikday.backend.transit.loader.KricStationMatcher.UnmatchedStationsException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** KRIC 역을 우리 역(이름 + 호선)에 연결하는 규칙 */
class KricStationMatcherTest {

	private final KricStationMatcher matcher = new KricStationMatcher(List.of(
		new StationRow(1, "충정로", "2호선", "SEOUL"),
		new StationRow(2, "충정로", "5호선", "SEOUL"),
		new StationRow(3, "시청·용인대", "용인에버라인", "GYEONGGI"),
		new StationRow(4, "능길", "4호선", "GYEONGGI"),
		new StationRow(5, "이수", "7호선", "SEOUL"),
		new StationRow(6, "수원", "수인분당선", "GYEONGGI"),
		new StationRow(7, "4.19민주묘지", "우이신설선", "SEOUL")));

	private static KricRouteStation kric(String lineCode, String name) {
		return new KricRouteStation("S1", lineCode, "000", name, 1);
	}

	@Test
	void 노선_코드는_호선_이름으로_바꾸고_괄호_부제를_떼고_맞춘다() {
		assertThat(matcher.match(kric("2", "충정로(경기대입구)"))).contains(1L);
		assertThat(matcher.match(kric("5", "충정로(경기대입구)"))).contains(2L);
		assertThat(matcher.match(kric("K1", "수원역"))).contains(6L);
	}

	@Test
	void 마침표는_가운뎃점으로_바꾸고_이름이_바뀐_역은_별칭으로_맞춘다() {
		assertThat(matcher.match(kric("E1", "시청.용인대"))).contains(3L);
		// 마침표가 이름의 일부인 역은 그대로 맞춘다
		assertThat(matcher.match(kric("UI", "4.19민주묘지"))).contains(7L);
		assertThat(matcher.match(kric("4", "신길온천"))).contains(4L);
		assertThat(matcher.match(kric("7", "총신대입구(이수)"))).contains(5L);
	}

	@Test
	void 수도권_밖이나_원본_오류로_뺀_역은_연결하지_않고_넘어간다() {
		assertThat(matcher.match(kric("1", "천안"))).isEmpty();
		assertThat(matcher.match(kric("5", "마곡"))).isEmpty();
	}

	@Test
	void 모르는_역은_모두_모아_한_번에_알린다() {
		List<KricRouteStation> stations = List.of(
			kric("2", "충정로(경기대입구)"),
			kric("2", "새로생긴역"),
			kric("1", "천안"),
			kric("9", "또새역"));

		assertThatThrownBy(() -> matcher.matchAll(stations))
			.isInstanceOf(UnmatchedStationsException.class)
			.hasMessageContaining("2개")
			.hasMessageContaining("2호선 새로생긴역")
			.hasMessageContaining("9호선 또새역");
	}

	@Test
	void 적재하지_않는_노선_코드면_멈춘다() {
		assertThatThrownBy(() -> matcher.match(kric("M1", "용유")))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("M1");
	}

	@Test
	void 기본_이름은_괄호_부제와_끝의_역을_뗀다() {
		assertThat(KricStationMatcher.baseName("청량리(서울시립대입구)")).isEqualTo("청량리");
		assertThat(KricStationMatcher.baseName("서울역")).isEqualTo("서울");
		assertThat(KricStationMatcher.baseName("역삼")).isEqualTo("역삼");
	}
}
