package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.NotificationOutbox;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

	/** 알림을 고르는 동안 한 서버만 진행. 다른 서버가 고르는 중이면 기다리지 않고 false, 트랜잭션이 끝나면 자동 해제 */
	@Query(value = "SELECT pg_try_advisory_xact_lock(hashtext('notification_outbox'))", nativeQuery = true)
	boolean tryLockForClaim();

	/**
	 * 발행할 알림을 저장한 순서대로 조회.
	 * 같은 회식의 앞선 알림을 다른 서버가 발행 중이면 순서가 바뀌지 않도록 제외
	 */
	@Query("""
		SELECT o FROM NotificationOutbox o
		WHERE o.publishedAt IS NULL
		AND NOT EXISTS (
			SELECT 1 FROM NotificationOutbox earlier
			WHERE earlier.roomId = o.roomId AND earlier.id <= o.id
			AND earlier.publishedAt IS NULL AND earlier.claimedUntil > :now)
		ORDER BY o.id""")
	List<NotificationOutbox> findPublishable(@Param("now") LocalDateTime now, Limit limit);

	long countByPublishedAtIsNull();

	@Transactional
	@Modifying
	@Query("UPDATE NotificationOutbox o SET o.publishedAt = :now WHERE o.id IN :ids")
	int markPublished(@Param("ids") Collection<Long> ids, @Param("now") LocalDateTime now);

	/** 발행하지 못한 알림을 바로 다시 시도할 수 있도록 해제 */
	@Transactional
	@Modifying
	@Query("UPDATE NotificationOutbox o SET o.claimedUntil = NULL WHERE o.id IN :ids AND o.publishedAt IS NULL")
	int release(@Param("ids") Collection<Long> ids);

	@Transactional
	@Modifying
	@Query("DELETE FROM NotificationOutbox o WHERE o.publishedAt < :before")
	int deletePublishedBefore(@Param("before") LocalDateTime before);
}
