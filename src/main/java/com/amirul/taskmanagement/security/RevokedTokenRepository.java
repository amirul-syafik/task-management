package com.amirul.taskmanagement.security;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface RevokedTokenRepository extends JpaRepository<RevokedToken, UUID> {
	boolean existsByJtiHash(String jtiHash);

	@Modifying
	@Transactional
	@Query(value = "INSERT INTO revoked_tokens (id, jti_hash, expires_at, revoked_at) "
			+ "VALUES (:id, :jtiHash, :expiresAt, :revokedAt) "
			+ "ON CONFLICT (jti_hash) DO NOTHING", nativeQuery = true)
	int revokeIfAbsent(@Param("id") UUID id, @Param("jtiHash") String jtiHash,
			@Param("expiresAt") Instant expiresAt, @Param("revokedAt") Instant revokedAt);
}
