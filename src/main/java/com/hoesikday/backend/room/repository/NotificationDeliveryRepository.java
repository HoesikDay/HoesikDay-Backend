package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.NotificationDelivery;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, Long> {

	boolean existsByNotificationIdAndUserId(Long notificationId, Long userId);

	@Transactional
	@Modifying
	@Query("DELETE FROM NotificationDelivery d WHERE d.createdAt < :before")
	int deleteCreatedBefore(@Param("before") LocalDateTime before);
}
