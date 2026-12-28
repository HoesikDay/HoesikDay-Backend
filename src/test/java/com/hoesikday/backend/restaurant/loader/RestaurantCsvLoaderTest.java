package com.hoesikday.backend.restaurant.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import com.hoesikday.backend.restaurant.entity.RestaurantSyncRun;
import com.hoesikday.backend.restaurant.repository.RestaurantSyncRunRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

class RestaurantCsvLoaderTest {

	@TempDir
	Path tempDir;

	@Test
	void 실행_이력_저장이_실패해도_원래_적재_오류를_던지고_저장_오류는_suppressed로_남긴다() throws Exception {
		Path csv = Files.writeString(tempDir.resolve("restaurants.csv"),
			"license_no,name,category,road_address,longitude,latitude\n");

		TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
		IllegalStateException loadError = new IllegalStateException("적재 실패");
		given(transactionTemplate.execute(any())).willThrow(loadError);

		// 시작 기록 저장은 성공하고, 실패 기록 저장은 DB 오류로 실패하는 상황
		RestaurantSyncRunRepository syncRunRepository = mock(RestaurantSyncRunRepository.class);
		DataAccessResourceFailureException saveError = new DataAccessResourceFailureException("DB 연결 끊김");
		given(syncRunRepository.save(any(RestaurantSyncRun.class)))
			.willAnswer(invocation -> invocation.getArgument(0))
			.willThrow(saveError);

		RestaurantCsvLoader loader = new RestaurantCsvLoader(mock(JdbcTemplate.class), transactionTemplate,
			syncRunRepository, new RestaurantLoadProperties(csv.toString(), 0.1));

		Throwable thrown = catchThrowable(() -> loader.run(new DefaultApplicationArguments()));

		assertThat(thrown).isSameAs(loadError);
		assertThat(thrown.getSuppressed()).containsExactly(saveError);
	}

	@Test
	void 실행_이력_저장이_성공하면_원래_적재_오류만_던진다() throws Exception {
		Path csv = Files.writeString(tempDir.resolve("restaurants.csv"),
			"license_no,name,category,road_address,longitude,latitude\n");

		TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
		IllegalStateException loadError = new IllegalStateException("적재 실패");
		willThrow(loadError).given(transactionTemplate).execute(any());

		RestaurantSyncRunRepository syncRunRepository = mock(RestaurantSyncRunRepository.class);
		given(syncRunRepository.save(any(RestaurantSyncRun.class))).willAnswer(invocation -> invocation.getArgument(0));

		RestaurantCsvLoader loader = new RestaurantCsvLoader(mock(JdbcTemplate.class), transactionTemplate,
			syncRunRepository, new RestaurantLoadProperties(csv.toString(), 0.1));

		Throwable thrown = catchThrowable(() -> loader.run(new DefaultApplicationArguments()));

		assertThat(thrown).isSameAs(loadError);
		assertThat(thrown.getSuppressed()).isEmpty();
	}
}
