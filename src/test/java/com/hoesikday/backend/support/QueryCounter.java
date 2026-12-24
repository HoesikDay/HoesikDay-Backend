package com.hoesikday.backend.support;

import jakarta.persistence.EntityManagerFactory;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/** N+1 확인용, Hibernate가 실행한 쿼리 수 */
public final class QueryCounter {

	private QueryCounter() {
	}

	public static long count(EntityManagerFactory entityManagerFactory, ThrowingCallable action) throws Exception {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		try {
			action.call();
			return statistics.getPrepareStatementCount();
		} catch (Exception | Error e) {
			throw e;
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}
}
