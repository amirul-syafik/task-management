package com.amirul.taskmanagement.auth.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.amirul.taskmanagement.auth.dto.LoginRequest;
import com.amirul.taskmanagement.auth.dto.TokenResponse;
import com.amirul.taskmanagement.auth.dto.UserProfileResponse;
import com.amirul.taskmanagement.security.AuthenticatedUser;
import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.security.jwt.JtiHasher;
import com.amirul.taskmanagement.security.jwt.JwtTokenService;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;

@Service
public class AuthenticationService {

	private static final Logger LOGGER = LoggerFactory.getLogger(AuthenticationService.class);

	private final AuthenticationManager authenticationManager;
	private final JwtTokenService jwtTokenService;
	private final UserRepository userRepository;
	private final RevokedTokenRepository revokedTokenRepository;
	private final Clock clock;

	public AuthenticationService(AuthenticationManager authenticationManager, JwtTokenService jwtTokenService,
			UserRepository userRepository, RevokedTokenRepository revokedTokenRepository, Clock clock) {
		this.authenticationManager = authenticationManager;
		this.jwtTokenService = jwtTokenService;
		this.userRepository = userRepository;
		this.revokedTokenRepository = revokedTokenRepository;
		this.clock = clock;
	}

	public TokenResponse login(LoginRequest request) {
		Authentication authentication;
		try {
			authentication = authenticationManager.authenticate(
					UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
		} catch (BadCredentialsException exception) {
			throw new InvalidCredentialsException();
		} catch (AuthenticationException exception) {
			logProviderFailure(exception);
			throw exception;
		} catch (RuntimeException exception) {
			logProviderFailure(exception);
			throw exception;
		}
		if (!(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)) {
			LOGGER.error("Authentication manager returned an unexpected principal type");
			throw new AuthenticationServiceException("Unexpected authenticated principal type");
		}
		return jwtTokenService.issue(authenticatedUser);
	}

	private void logProviderFailure(RuntimeException exception) {
		LOGGER.error("Authentication provider failed during login ({})", exception.getClass().getSimpleName());
	}

	public void logout(Jwt jwt) {
		if (jwt.getId() == null || jwt.getExpiresAt() == null) {
			throw new AuthenticationServiceException("Authenticated JWT is missing revocation claims");
		}
		revokedTokenRepository.revokeIfAbsent(UUID.randomUUID(), JtiHasher.sha256(jwt.getId()),
				jwt.getExpiresAt(), clock.instant());
	}

	public UserProfileResponse currentUser(UUID userId) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new AuthenticationServiceException("Authenticated account is unavailable"));
		return new UserProfileResponse(user.getId(), user.getUsername(), user.getRole(), user.isPasswordChangeRequired());
	}
}
