package com.amirul.taskmanagement.security.jwt;

import java.util.Set;
import java.util.UUID;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

public final class JwtClaimsValidator implements OAuth2TokenValidator<Jwt> {

	private static final Set<String> VALID_ROLES = Set.of("ADMIN", "USER");
	private static final OAuth2Error INVALID_TOKEN = new OAuth2Error(
			OAuth2ErrorCodes.INVALID_TOKEN, "The JWT is missing valid required claims", null);

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		Object roleClaim = jwt.getClaims().get("role");
		Object credentialVersion = jwt.getClaims().get("cv");
		if (!isCanonicalUuid(jwt.getSubject()) || !isCanonicalUuid(jwt.getId())
				|| jwt.getIssuedAt() == null || jwt.getExpiresAt() == null
				|| !jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
				|| !(roleClaim instanceof String role) || !VALID_ROLES.contains(role)
				|| !isLegacyOrValidCredentialVersion(credentialVersion)) {
			return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
		}
		return OAuth2TokenValidatorResult.success();
	}

	private boolean isLegacyOrValidCredentialVersion(Object value) {
		return JwtCredentialVersion.parse(value).isPresent();
	}

	private boolean isCanonicalUuid(String value) {
		if (value == null) {
			return false;
		}
		try {
			return UUID.fromString(value).toString().equals(value);
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}
}
