package com.amirul.taskmanagement.security;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.amirul.taskmanagement.user.User;

public final class AuthenticatedUser implements UserDetails, CredentialsContainer {

	private final UUID id;
	private final String username;
	private String passwordHash;
	private final String role;
	private final long credentialVersion;

	public AuthenticatedUser(User user) {
		this(user.getId(), user.getUsername(), user.getPasswordHash(), user.getRole().name(), user.getCredentialVersion());
	}

	public AuthenticatedUser(UUID id, String username, String passwordHash, String role) {
		this(id, username, passwordHash, role, 0);
	}

	public AuthenticatedUser(UUID id, String username, String passwordHash, String role, long credentialVersion) {
		this.id = id;
		this.username = username;
		this.passwordHash = passwordHash;
		this.role = role;
		this.credentialVersion = credentialVersion;
	}

	public UUID getId() { return id; }
	public String getRole() { return role; }
	public long getCredentialVersion() { return credentialVersion; }

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return List.of(new SimpleGrantedAuthority("ROLE_" + role));
	}

	@Override
	public String getPassword() { return passwordHash; }

	@Override
	public String getUsername() { return username; }

	@Override
	public boolean isAccountNonExpired() { return true; }

	@Override
	public boolean isAccountNonLocked() { return true; }

	@Override
	public boolean isCredentialsNonExpired() { return true; }

	@Override
	public boolean isEnabled() { return true; }

	@Override
	public void eraseCredentials() { passwordHash = null; }
}
