package com.hoesikday.backend.user.repository;

import com.hoesikday.backend.user.entity.DeviceToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

	Optional<DeviceToken> findByTokenHash(String tokenHash);

	/**
	 * 쓸 수 있는 토큰: 무효화되지 않았고 사용자가 삭제되지 않았다.
	 * 사용자를 함께 읽어(join fetch) 인증 후 사용자 ID를 꺼낼 때 추가 조회가 없다.
	 */
	@Query("""
		select t from DeviceToken t join fetch t.user u
		where t.tokenHash = :tokenHash and t.revokedAt is null and u.deletedAt is null""")
	Optional<DeviceToken> findActiveByTokenHash(String tokenHash);
}
