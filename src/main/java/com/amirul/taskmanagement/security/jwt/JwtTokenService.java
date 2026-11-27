package com.amirul.taskmanagement.security.jwt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import com.amirul.taskmanagement.auth.dto.TokenResponse;
import com.amirul.taskmanagement.security.AuthenticatedUser;

@Service
public class JwtTokenService {

	public static final Duration ACCESS_TOKEN_LIFETIME = Duration.ofMinutes(15);

	private final JwtEncoder jwtEncoder;
	private final Clock clock;
	private final String issuer;

	public JwtTokenService(JwtEncoder jwtEncoder, Clock clock,
			@Value("${app.security.jwt.issuer}") String issuer) {
		this.jwtEncoder = jwtEncoder;
		this.clock = clock;
		this.issuer = issuer;
	}

	public TokenResponse issue(AuthenticatedUser user) {
		Instant issuedAt = clock.instant();
		Instant expiresAt = issuedAt.plus(ACCESS_TOKEN_LIFETIME);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(issuer)
				.subject(user.getId().toString())
				.issuedAt(issuedAt)
				.expiresAt(expiresAt)
				.id(UUID.randomUUID().toString())
				.claim("role", user.getRole())
				.claim("cv", user.getCredentialVersion())
				.build();
		JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
		String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new TokenResponse(accessToken, "Bearer", Duration.between(issuedAt, expiresAt).toSeconds());
	}
}
