package com.hoesikday.backend.user.repository;

import com.hoesikday.backend.user.entity.DeviceToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

	Optional<DeviceToken> findByTokenHash(String tokenHash);

	/** 무효화되지 않았고 사용자가 삭제되지 않은 토큰. 추가 조회가 없도록 사용자도 함께 조회 */
	@Query("""
		select t from DeviceToken t join fetch t.user u
		where t.tokenHash = :tokenHash and t.revokedAt is null and u.deletedAt is null""")
	Optional<DeviceToken> findActiveByTokenHash(String tokenHash);
}
