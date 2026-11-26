package com.amirul.taskmanagement.security;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.Check;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "revoked_tokens",
		uniqueConstraints = @UniqueConstraint(name = "uk_revoked_tokens_jti_hash", columnNames = "jti_hash"),
		indexes = @Index(name = "idx_revoked_tokens_expires_at", columnList = "expires_at"))
@Check(constraints = "jti_hash ~ '^[0-9a-f]{64}$'")
public class RevokedToken {

	@Id
	@UuidGenerator
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(name = "jti_hash", nullable = false, length = 64)
	private String jtiHash;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at", nullable = false, updatable = false)
	private Instant revokedAt;

	protected RevokedToken() {
	}

	public RevokedToken(String jtiHash, Instant expiresAt) {
		this.jtiHash = jtiHash;
		this.expiresAt = expiresAt;
	}

	@PrePersist
	void onCreate() {
		revokedAt = Instant.now();
	}

	public UUID getId() { return id; }
	public String getJtiHash() { return jtiHash; }
	public Instant getExpiresAt() { return expiresAt; }
	public Instant getRevokedAt() { return revokedAt; }
}
