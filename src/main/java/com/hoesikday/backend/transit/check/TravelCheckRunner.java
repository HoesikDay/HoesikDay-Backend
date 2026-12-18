package com.hoesikday.backend.transit.check;

import com.hoesikday.backend.holiday.repository.HolidayRepository;
import com.hoesikday.backend.route.client.KakaoTransitApiResponse;
import com.hoesikday.backend.route.client.KakaoTransitClient;
import com.hoesikday.backend.route.client.LatLng;
import com.hoesikday.backend.route.exception.RouteException;
import com.hoesikday.backend.transit.check.TravelEstimator.Estimate;
import com.hoesikday.backend.transit.entity.DayType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 장소 후보 이동 시간 추정을 카카오 대중교통 길찾기와 비교한다 (#68). 서비스 코드에 넣기 전에 추정이 쓸 만한지 확인하는 수동 도구다.
 * <ol>
 *   <li>방 파일(회사·후보 가게·집)을 읽어 회사 → 가게, 가게 → 집 경로를 만든다.
 *       {@code --travel-check.generate=true}면 대신 DB에서 방을 새로 골라 파일에 쓰고 끝낸다 ({@link RoomSetGenerator})</li>
 *   <li>경로마다 지금 시각에 출발한다고 보고 그래프(가)·시각표(가′)로 추정한다 ({@link TravelEstimator})</li>
 *   <li>카카오 대중교통 길찾기를 부른다. 카카오는 출발 시각을 지정할 수 없어 부르는 시각 기준이다.
 *       밤 경로를 재려면 밤에 실행한다. 경로 60개면 60건 (무료 하루 1,000건)</li>
 *   <li>결과 표(csv)와 요약(txt)을 outputDir에 쓰고 요약을 로그로 남긴다 ({@link TravelCheckReport}).
 *       카카오 응답이 들어 있어 git에 올리지 않는 폴더에 둔다</li>
 * </ol>
 * travel-check profile로 실행할 때만 빈으로 등록되므로 평소 서버 실행에는 영향이 없다.
 */
@Slf4j
@Component
@Profile(TravelCheckRunner.PROFILE)
@EnableConfigurationProperties(TravelCheckProperties.class)
public class TravelCheckRunner implements ApplicationRunner {

	static final String PROFILE = "travel-check";

	/** 이 시각 전이면 전날 운행일의 늦은 열차로 본다 (시각표는 자정을 넘긴 열차를 86400초 넘게 적는다) */
	private static final int SERVICE_DAY_START_HOUR = 4;

	private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");

	private final TravelCheckProperties properties;
	private final RoomSetGenerator generator;
	private final TravelEstimator estimator;
	private final KakaoTransitClient kakaoTransitClient;
	private final HolidayRepository holidayRepository;
	private final Clock clock;
	private final ConfigurableApplicationContext context;

	TravelCheckRunner(TravelCheckProperties properties, RoomSetGenerator generator, TravelEstimator estimator,
		KakaoTransitClient kakaoTransitClient, HolidayRepository holidayRepository, Clock clock,
		ConfigurableApplicationContext context) {
		this.properties = properties;
		this.generator = generator;
		this.estimator = estimator;
		this.kakaoTransitClient = kakaoTransitClient;
		this.holidayRepository = holidayRepository;
		this.clock = clock;
		this.context = context;
	}

	@Override
	public void run(ApplicationArguments args) {
		check();
		// 예약 작업(@Scheduled) 스레드가 남아 있어 그냥 두면 프로세스가 끝나지 않는다. 실패하면 Spring이 예외로 끝낸다
		System.exit(SpringApplication.exit(context));
	}

	private void check() {
		Path roomsFile = Path.of(properties.roomsFile());
		if (properties.generate()) {
			List<CheckPoint> points = generator.generate(properties.seed());
			RoomSetFile.write(roomsFile, points);
			log.info("방 {}개 ({}개 지점)를 {}에 썼습니다. 카카오는 부르지 않았습니다.",
				RoomSetGenerator.ROOMS.size(), points.size(), roomsFile.toAbsolutePath());
			return;
		}

		List<CheckRoute> routes = CheckRoute.of(RoomSetFile.read(roomsFile));
		estimator.load();
		LocalDateTime startedAt = LocalDateTime.now(clock);
		log.info("경로 {}개를 잽니다 (카카오 {}건 호출).", routes.size(), routes.size());

		List<RouteResult> results = new ArrayList<>();
		for (CheckRoute route : routes) {
			results.add(measure(route));
			sleep(properties.kakaoDelayMillis());
		}

		String summary = TravelCheckReport.summary(results, properties);
		String name = "travel-check-" + startedAt.format(FILE_TIME);
		Path outputDir = Path.of(properties.outputDir());
		write(outputDir.resolve(name + ".csv"), csv(results));
		write(outputDir.resolve(name + ".txt"), List.of(header(startedAt), summary));
		log.info("\n{}\n{}", header(startedAt), summary);
		log.info("결과를 {}에 썼습니다.", outputDir.resolve(name).toAbsolutePath());
	}

	private RouteResult measure(CheckRoute route) {
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate serviceDate = now.getHour() < SERVICE_DAY_START_HOUR ? now.toLocalDate().minusDays(1)
			: now.toLocalDate();
		int departure = now.toLocalTime().toSecondOfDay() + (now.getHour() < SERVICE_DAY_START_HOUR ? 86_400 : 0);
		Estimate estimate = estimator.estimate(route, departure, dayType(serviceDate));

		try {
			List<KakaoTransitApiResponse.Route> kakao = kakaoTransitClient.find(
				new LatLng(route.from().latitude(), route.from().longitude()),
				new LatLng(route.to().latitude(), route.to().longitude()));
			return new RouteResult(route, estimate, KakaoBreakdown.fastest(kakao), KakaoBreakdown.fastestSubway(kakao),
				null);
		} catch (RouteException e) {
			// 원인(키·한도·장애)은 KakaoTransitClient가 로그로 남긴다
			return new RouteResult(route, estimate, Optional.empty(), Optional.empty(), e.getErrorCode().getCode());
		}
	}

	private DayType dayType(LocalDate date) {
		boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
		return weekend || holidayRepository.existsById(date) ? DayType.HOLIDAY : DayType.WEEKDAY;
	}

	private String header(LocalDateTime startedAt) {
		return "이동 시간 검증 " + startedAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + " ("
			+ dayType(startedAt.toLocalDate()) + ", 방 파일 " + properties.roomsFile() + ")";
	}

	private static List<String> csv(List<RouteResult> results) {
		List<String> lines = new ArrayList<>();
		lines.add(String.join(",", "room", "direction", "from", "to", "from_station", "to_station", "walk_from",
			"walk_to", "direct_walk", "wait", "graph_ride", "graph_total", "timetable_ride", "timetable_runs",
			"timetable_total", "kakao_type", "kakao_total", "kakao_ride", "kakao_transfer_walk", "kakao_rest",
			"kakao_transfers", "kakao_express", "kakao_lines", "kakao_subway_total", "kakao_subway_ride",
			"kakao_subway_transfer_walk", "kakao_subway_rest", "kakao_subway_express", "kakao_subway_lines",
			"graph_error", "timetable_error", "kakao_error"));
		for (RouteResult result : results) {
			Estimate estimate = result.estimate();
			Optional<KakaoBreakdown> fastest = result.kakaoFastest();
			Optional<KakaoBreakdown> subway = result.kakaoSubway();
			lines.add(String.join(",",
				String.valueOf(result.route().room()),
				result.route().direction().name(),
				text(result.route().from().name()),
				text(result.route().to().name()),
				text(estimate.fromStation()),
				text(estimate.toStation()),
				number(estimate.walkFrom()),
				number(estimate.walkTo()),
				number(estimate.directWalk()),
				number(estimate.waitMinutes()),
				number(estimate.graphRide()),
				number(estimate.graphTotal()),
				number(estimate.timetableRide()),
				String.valueOf(estimate.timetableRuns()),
				number(estimate.timetableTotal()),
				text(fastest.map(KakaoBreakdown::type).orElse(null)),
				number(fastest.map(KakaoBreakdown::total)),
				number(fastest.map(KakaoBreakdown::ride)),
				number(fastest.map(KakaoBreakdown::transferWalk)),
				number(fastest.map(KakaoBreakdown::rest)),
				fastest.map(kakao -> String.valueOf(kakao.transfers())).orElse(""),
				fastest.map(kakao -> String.valueOf(kakao.express())).orElse(""),
				text(fastest.map(KakaoBreakdown::lines).orElse(null)),
				number(subway.map(KakaoBreakdown::total)),
				number(subway.map(KakaoBreakdown::ride)),
				number(subway.map(KakaoBreakdown::transferWalk)),
				number(subway.map(KakaoBreakdown::rest)),
				subway.map(kakao -> String.valueOf(kakao.express())).orElse(""),
				text(subway.map(KakaoBreakdown::lines).orElse(null)),
				number(result.error(TravelCheckReport.Method.GRAPH, TravelCheckReport.Baseline.FASTEST)),
				number(result.error(TravelCheckReport.Method.TIMETABLE, TravelCheckReport.Baseline.FASTEST)),
				text(result.kakaoError())));
		}
		return lines;
	}

	private static String text(String value) {
		return value == null ? "" : RoomSetFile.sanitize(value);
	}

	private static String number(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}

	private static String number(OptionalDouble value) {
		return value.isPresent() ? number(value.getAsDouble()) : "";
	}

	private static String number(Optional<Double> value) {
		return value.map(TravelCheckRunner::number).orElse("");
	}

	private static void write(Path file, List<String> lines) {
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			// 엑셀에서 열 때 한글이 깨지지 않게 BOM을 붙인다
			Files.writeString(file, "\uFEFF" + String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("결과를 쓰지 못했습니다: " + file, e);
		}
	}

	private static void sleep(long millis) {
		if (millis <= 0) {
			return;
		}
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("검증이 중단됐습니다.", e);
		}
	}
}
