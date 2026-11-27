package com.amirul.taskmanagement.security.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.Optional;

import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRole;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.amirul.taskmanagement.security.TestRsaKeys;
import com.amirul.taskmanagement.security.jwt.JwtRevocationValidator;
import com.amirul.taskmanagement.security.jwt.RsaKeyMaterial;
import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.user.UserRepository;

class JwtConfigurationClockSkewTests {

	private static final String ISSUER = "https://task-management-test";
	private static final Instant ISSUED_AT = Instant.parse("2026-01-01T00:00:00Z");
	private static final Instant EXPIRES_AT = Instant.parse("2026-01-01T00:15:00Z");

	@Test
	void acceptsTokenBeforeExpirationUsingTheConfiguredApplicationDecoder() {
		JwtDecoder decoder = applicationDecoder(Clock.fixed(EXPIRES_AT.minusSeconds(1), ZoneOffset.UTC));

		decoder.decode(token());
	}

	@Test
	void rejectsTokenAtExpirationUsingTheConfiguredApplicationDecoder() {
		JwtDecoder decoder = applicationDecoder(Clock.fixed(EXPIRES_AT, ZoneOffset.UTC));

		assertThatThrownBy(() -> decoder.decode(token())).isInstanceOf(JwtException.class);
	}

	@Test
	void rejectsTokenAfterExpirationWithoutSixtySecondGracePeriod() {
		JwtDecoder decoder = applicationDecoder(Clock.fixed(EXPIRES_AT.plusSeconds(1), ZoneOffset.UTC));

		assertThatThrownBy(() -> decoder.decode(token())).isInstanceOf(JwtException.class);
	}

	private JwtDecoder applicationDecoder(Clock clock) {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		when(users.findById(any(UUID.class))).thenAnswer(invocation -> Optional.of(new User("test-user", "not-used", UserRole.USER)));
		when(revokedTokens.existsByJtiHash(anyString())).thenReturn(false);
		JwtRevocationValidator revocationValidator = new JwtRevocationValidator(revokedTokens, users);
		var keyPair = TestRsaKeys.KEY_PAIR;
		return new JwtConfiguration().jwtDecoder(
				new RsaKeyMaterial((RSAPublicKey) keyPair.getPublic(), (RSAPrivateKey) keyPair.getPrivate()),
				revocationValidator, ISSUER, clock);
	}

	private String token() {
		var keyPair = TestRsaKeys.KEY_PAIR;
		JwtEncoder encoder = NimbusJwtEncoder.withKeyPair(
				(RSAPublicKey) keyPair.getPublic(), (RSAPrivateKey) keyPair.getPrivate())
				.algorithm(SignatureAlgorithm.RS256)
				.build();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(ISSUER)
				.subject(UUID.randomUUID().toString())
				.issuedAt(ISSUED_AT)
				.expiresAt(EXPIRES_AT)
				.id(UUID.randomUUID().toString())
				.claim("role", "USER")
				.build();
		return encoder.encode(JwtEncoderParameters.from(
				org.springframework.security.oauth2.jwt.JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
				.getTokenValue();
	}
}
