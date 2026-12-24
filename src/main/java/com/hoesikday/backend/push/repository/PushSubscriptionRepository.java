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

	List<PushSubscription> findByUserIdIn(Collection<Long> userIds);

	@Transactional
	@Modifying
	@Query("DELETE FROM PushSubscription s WHERE s.user.id = :userId")
	int deleteByUserId(@Param("userId") Long userId);

	/** 만료된 구독 삭제. 주소로 지우므로 그사이 새로 만든 구독은 유지 */
	@Transactional
	@Modifying
	@Query("DELETE FROM PushSubscription s WHERE s.endpoint = :endpoint")
	int deleteByEndpoint(@Param("endpoint") String endpoint);
}
