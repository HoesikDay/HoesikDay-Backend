package com.hoesikday.backend.transit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.hoesikday.backend.TestcontainersConfiguration;
import com.hoesikday.backend.support.PlaceFixtures;
import com.hoesikday.backend.transit.entity.DayType;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 막차 계산 (실제 PostgreSQL에 역·열차 연결을 넣고 다시 읽는다). 환승은 4분이다.
 * <p>
 * 1호선 A → 시청, 2호선 시청 → 집(H). 시청은 1호선·2호선이 같은 역 묶음이다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LastTrainCalculatorTest {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private LastTrainCalculator calculator;

	private long a1;
	private long cityHall1;
	private long cityHall2;
	private long home2;
	private long beforeHome2;
	private long island;

	@BeforeEach
	void setUp() {
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
		a1 = PlaceFixtures.station(jdbcTemplate, "서울역", "1호선", 37.5547, 126.9707);
		cityHall1 = PlaceFixtures.station(jdbcTemplate, "시청", "1호선", 37.5657, 126.9769);
		cityHall2 = PlaceFixtures.station(jdbcTemplate, "시청", "2호선", 37.5640, 126.9770);
		beforeHome2 = PlaceFixtures.station(jdbcTemplate, "을지로입구", "2호선", 37.5660, 126.9822);
		home2 = PlaceFixtures.station(jdbcTemplate, "을지로3가", "2호선", 37.5662, 126.9910);
		island = PlaceFixtures.station(jdbcTemplate, "외딴", "2호선", 37.40, 127.10);

		// 1호선: 서울역 23:00 → 시청 23:10 (운행 0), 서울역 23:30 → 시청 23:40 (운행 1)
		connection("WEEKDAY", 0, a1, "23:00", cityHall1, "23:10");
		connection("WEEKDAY", 1, a1, "23:30", cityHall1, "23:40");
		// 2호선: 시청 23:20 → 을지로입구 23:22 → 을지로3가 23:25 (운행 2), 시청 23:42 → ... 23:47 (운행 3)
		connection("WEEKDAY", 2, cityHall2, "23:20", beforeHome2, "23:22");
		connection("WEEKDAY", 2, beforeHome2, "23:22", home2, "23:25");
		connection("WEEKDAY", 3, cityHall2, "23:42", beforeHome2, "23:44");
		connection("WEEKDAY", 3, beforeHome2, "23:44", home2, "23:47");
		calculator.reload();
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.execute("TRUNCATE subway_stations CASCADE");
		calculator.reload();
	}

	@Test
	void 갈아탈_열차가_끊기면_그보다_이른_열차가_막차다() {
		// 서울역 23:30 열차는 시청 23:40 도착 + 환승 4분 = 23:44라 2호선 23:42를 놓친다 → 23:00 열차가 막차
		assertThat(calculator.lastDepartures(home2, DayType.WEEKDAY, List.of(a1)))
			.containsExactly(entry(a1, seconds("23:00")));
	}

	@Test
	void 역_묶음의_어느_노선에서든_타고_같은_열차를_계속_타도_된다() {
		// 시청은 1호선으로 물어도 2호선 23:42가 막차다. 을지로입구는 같은 운행을 계속 타서 23:44
		assertThat(calculator.lastDepartures(home2, DayType.WEEKDAY, List.of(cityHall1, beforeHome2)))
			.containsOnly(entry(cityHall1, seconds("23:42")), entry(beforeHome2, seconds("23:44")));
	}

	@Test
	void 자정을_넘긴_막차는_24시간을_더한_시각이다() {
		connection("WEEKDAY", 4, cityHall2, "00:10", beforeHome2, "00:12");
		connection("WEEKDAY", 4, beforeHome2, "00:12", home2, "00:15");
		calculator.reload();

		assertThat(calculator.lastDepartures(home2, DayType.WEEKDAY, List.of(cityHall2)))
			.containsExactly(entry(cityHall2, 24 * 3600 + seconds("00:10")));
	}

	@Test
	void 휴일은_휴일_연결로_계산하고_휴일_연결이_없으면_평일_연결을_쓴다() {
		assertThat(calculator.lastDepartures(home2, DayType.HOLIDAY, List.of(cityHall2)))
			.containsExactly(entry(cityHall2, seconds("23:42")));

		connection("HOLIDAY", 0, cityHall2, "22:30", home2, "22:35");
		calculator.reload();

		assertThat(calculator.lastDepartures(home2, DayType.HOLIDAY, List.of(cityHall2)))
			.containsExactly(entry(cityHall2, seconds("22:30")));
		assertThat(calculator.lastDepartures(home2, DayType.WEEKDAY, List.of(cityHall2)))
			.containsExactly(entry(cityHall2, seconds("23:42")));
	}

	@Test
	void 집과_같은_역이거나_갈_수_없거나_없는_역은_빼고_준다() {
		assertThat(calculator.lastDepartures(home2, DayType.WEEKDAY, List.of(home2, island, 999_999L, a1)))
			.containsOnlyKeys(a1);
		// 집에서 다른 역으로 가는 연결이 없으면 모두 빈 결과다
		assertThat(calculator.lastDepartures(a1, DayType.WEEKDAY, List.of(home2))).isEmpty();
		assertThat(calculator.lastDepartures(999_999L, DayType.WEEKDAY, List.of(a1))).isEmpty();
	}

	private void connection(String dayType, int trip, long from, String departure, long to, String arrival) {
		jdbcTemplate.update("INSERT INTO train_connections (day_type, trip, from_station_id, departure_seconds, "
				+ "to_station_id, arrival_seconds) VALUES (?, ?, ?, ?, ?, ?)", dayType, trip, from,
			serviceSeconds(departure), to, serviceSeconds(arrival));
	}

	/** 03시 전은 다음 날 (적재와 같은 기준) */
	private static int serviceSeconds(String clock) {
		int value = seconds(clock);
		return value < 3 * 3600 ? value + 24 * 3600 : value;
	}

	private static int seconds(String clock) {
		String[] parts = clock.split(":");
		return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60;
	}
}
