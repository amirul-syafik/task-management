package com.amirul.taskmanagement.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.argThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import com.amirul.taskmanagement.auth.dto.LoginRequest;
import com.amirul.taskmanagement.auth.dto.TokenResponse;
import com.amirul.taskmanagement.security.AuthenticatedUser;
import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.security.jwt.JwtTokenService;
import com.amirul.taskmanagement.user.UserRepository;

class AuthenticationServiceTests {

	private AuthenticationManager authenticationManager;
	private JwtTokenService jwtTokenService;
	private UserRepository userRepository;
	private RevokedTokenRepository revokedTokenRepository;
	private AuthenticationService service;

	@BeforeEach
	void setUp() {
		authenticationManager = mock(AuthenticationManager.class);
		jwtTokenService = mock(JwtTokenService.class);
		userRepository = mock(UserRepository.class);
		revokedTokenRepository = mock(RevokedTokenRepository.class);
		service = new AuthenticationService(authenticationManager, jwtTokenService, userRepository,
				revokedTokenRepository, Clock.fixed(Instant.parse("2026-11-26T00:00:00Z"), ZoneOffset.UTC));
	}

	@Test
	void authenticatesThroughSpringAuthenticationManagerBeforeIssuingToken() {
		UUID userId = UUID.randomUUID();
		AuthenticatedUser principal = new AuthenticatedUser(userId, "admin", "bcrypt-hash", "ADMIN");
		var authenticated = UsernamePasswordAuthenticationToken.authenticated(principal, null,
				List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
		when(authenticationManager.authenticate(any())).thenReturn(authenticated);
		when(jwtTokenService.issue(principal)).thenReturn(new TokenResponse("signed.jwt.token", "Bearer", 900));

		TokenResponse response = service.login(new LoginRequest(" Admin ", "password"));

		assertThat(response.accessToken()).isEqualTo("signed.jwt.token");
		assertThat(response.expiresIn()).isEqualTo(900);
		verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
		verify(jwtTokenService).issue(principal);
	}

	@Test
	void issuesTheCredentialSnapshotReturnedByAuthenticationWithoutReloadingANewerVersion() {
		var account = new com.amirul.taskmanagement.user.User("member", "old-hash",
				com.amirul.taskmanagement.user.UserRole.USER);
		AuthenticatedUser principalVerifiedWithOldHash = new AuthenticatedUser(account);
		when(authenticationManager.authenticate(any())).thenAnswer(invocation -> {
			// Model a password update committing after the provider loaded and verified this principal.
			account.changePassword("replacement-hash");
			return UsernamePasswordAuthenticationToken.authenticated(principalVerifiedWithOldHash, null,
					principalVerifiedWithOldHash.getAuthorities());
		});
		when(jwtTokenService.issue(any(AuthenticatedUser.class)))
				.thenReturn(new TokenResponse("signed.jwt.token", "Bearer", 900));

		service.login(new LoginRequest("member", "old-password"));

		assertThat(account.getCredentialVersion()).isEqualTo(1L);
		verify(jwtTokenService).issue(argThat(principal -> principal.getCredentialVersion() == 0L));
	}

	@Test
	void normalizesAllAuthenticationFailuresToOneGenericLoginError() {
		when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("user was not found"));

		assertThatThrownBy(() -> service.login(new LoginRequest("missing", "wrong")))
				.isInstanceOf(InvalidCredentialsException.class)
				.hasMessage("Invalid username or password");
	}

	@Test
	void logoutStoresOnlyTheJtiHashAndExpiration() {
		String jti = UUID.randomUUID().toString();
		Instant expiresAt = Instant.parse("2026-11-26T00:15:00Z");
		Jwt jwt = Jwt.withTokenValue("raw.jwt.token")
				.header("alg", "RS256")
				.claim("jti", jti)
				.expiresAt(expiresAt)
				.build();

		service.logout(jwt);

		org.mockito.ArgumentCaptor<String> hash = org.mockito.ArgumentCaptor.forClass(String.class);
		verify(revokedTokenRepository).revokeIfAbsent(any(UUID.class), hash.capture(),
				org.mockito.ArgumentMatchers.eq(expiresAt),
				org.mockito.ArgumentMatchers.eq(Instant.parse("2026-11-26T00:00:00Z")));
		assertThat(hash.getValue()).hasSize(64).isNotEqualTo("raw.jwt.token");
	}
}
