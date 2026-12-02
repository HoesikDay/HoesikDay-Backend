package com.hoesikday.backend.user.repository;

import com.hoesikday.backend.user.entity.DeviceToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

	Optional<DeviceToken> findByTokenHash(String tokenHash);
}
