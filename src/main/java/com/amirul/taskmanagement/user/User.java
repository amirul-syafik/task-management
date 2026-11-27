package com.amirul.taskmanagement.user;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Check;
import org.hibernate.annotations.UuidGenerator;

import com.amirul.taskmanagement.task.Task;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "users", uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uk_users_username", columnNames = "username"))
@Check(constraints = "username = lower(regexp_replace(username, '^[[:space:]]+|[[:space:]]+$', '', 'g')) AND username <> '' AND role IN ('ADMIN', 'USER') AND credential_version >= 0")
public class User {

	@Id
	@UuidGenerator
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(nullable = false, length = 100)
	private String username;

	@Column(name = "password_hash", nullable = false, length = 60)
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private UserRole role;

	@Column(name = "password_change_required", nullable = false)
	private boolean passwordChangeRequired;

	@Column(name = "credential_version", nullable = false)
	private long credentialVersion;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@OneToMany(mappedBy = "createdBy")
	private java.util.List<Task> createdTasks = new java.util.ArrayList<>();

	@OneToMany(mappedBy = "assignedTo")
	private java.util.List<Task> assignedTasks = new java.util.ArrayList<>();

	protected User() {
	}

	public User(String username, String passwordHash, UserRole role) {
		this(username, passwordHash, role, false);
	}

	public User(String username, String passwordHash, UserRole role, boolean passwordChangeRequired) {
		this.username = UsernameNormalizer.normalize(username);
		this.passwordHash = passwordHash;
		this.role = role;
		this.passwordChangeRequired = passwordChangeRequired;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		createdAt = now;
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public UUID getId() { return id; }
	public String getUsername() { return username; }
	public String getPasswordHash() { return passwordHash; }
	public UserRole getRole() { return role; }
	public boolean isPasswordChangeRequired() { return passwordChangeRequired; }
	public long getCredentialVersion() { return credentialVersion; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void changePassword(String encodedPassword) {
		passwordHash = encodedPassword;
		passwordChangeRequired = false;
		credentialVersion = Math.incrementExact(credentialVersion);
	}
}
