package com.hoesikday.backend.push.repository;

import com.hoesikday.backend.push.entity.PushSubscription;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {

	Optional<PushSubscription> findByUserId(Long userId);

	Optional<PushSubscription> findByEndpoint(String endpoint);

	/** 알림을 받을 사람들의 구독 (구독하지 않은 사람은 빠진다) */
	List<PushSubscription> findByUserIdIn(Collection<Long> userIds);

	@Transactional
	@Modifying
	@Query("DELETE FROM PushSubscription s WHERE s.user.id = :userId")
	int deleteByUserId(@Param("userId") Long userId);

	/** 푸시 서버가 만료됐다고 한 구독을 지운다. 그사이 같은 사용자가 새로 구독했으면(주소가 다르면) 남긴다 */
	@Transactional
	@Modifying
	@Query("DELETE FROM PushSubscription s WHERE s.endpoint = :endpoint")
	int deleteByEndpoint(@Param("endpoint") String endpoint);
}
