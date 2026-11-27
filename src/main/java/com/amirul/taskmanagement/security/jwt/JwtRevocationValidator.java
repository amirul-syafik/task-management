package com.amirul.taskmanagement.security.jwt;

import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.user.UserRepository;

@Component
public class JwtRevocationValidator implements OAuth2TokenValidator<Jwt> {

	private static final OAuth2Error INVALID_TOKEN = new OAuth2Error(
			OAuth2ErrorCodes.INVALID_TOKEN, "The JWT is revoked or its account is unavailable", null);

	private final RevokedTokenRepository revokedTokenRepository;
	private final UserRepository userRepository;

	public JwtRevocationValidator(RevokedTokenRepository revokedTokenRepository, UserRepository userRepository) {
		this.revokedTokenRepository = revokedTokenRepository;
		this.userRepository = userRepository;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		UUID userId;
		try {
			userId = UUID.fromString(jwt.getSubject());
			UUID.fromString(jwt.getId());
		} catch (IllegalArgumentException | NullPointerException exception) {
			return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
		}
		var credentialVersion = JwtCredentialVersion.parse(jwt.getClaims().get("cv"));
		if (credentialVersion.isEmpty()) {
			return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
		}
		try {
			var account = userRepository.findById(userId);
			if (account.isEmpty() || account.get().getCredentialVersion() != credentialVersion.getAsLong()
					|| revokedTokenRepository.existsByJtiHash(JtiHasher.sha256(jwt.getId()))) {
				return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
			}
			return OAuth2TokenValidatorResult.success();
		} catch (DataAccessException exception) {
			throw new AuthenticationServiceException("JWT eligibility validation is unavailable", exception);
		}
	}
}
