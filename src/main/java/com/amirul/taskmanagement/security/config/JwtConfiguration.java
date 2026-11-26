package com.amirul.taskmanagement.security.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;

import com.amirul.taskmanagement.security.jwt.JwtClaimsValidator;
import com.amirul.taskmanagement.security.jwt.JwtRevocationValidator;
import com.amirul.taskmanagement.security.jwt.RsaKeyLoader;
import com.amirul.taskmanagement.security.jwt.RsaKeyMaterial;

@Configuration(proxyBeanMethods = false)
public class JwtConfiguration {

	@Bean
	RsaKeyMaterial rsaKeyMaterial(Environment environment, ResourceLoader resourceLoader) {
		String privateLocation = environment.getProperty("JWT_PRIVATE_KEY_FILE");
		String publicLocation = environment.getProperty("JWT_PUBLIC_KEY_FILE");
		if (privateLocation == null || privateLocation.isBlank()
				|| publicLocation == null || publicLocation.isBlank()) {
			throw new IllegalStateException("JWT_PRIVATE_KEY_FILE and JWT_PUBLIC_KEY_FILE must point to PEM key files");
		}
		if (!privateLocation.startsWith("file:") || !publicLocation.startsWith("file:")) {
			throw new IllegalStateException("JWT key locations must use file: URIs outside the application classpath");
		}
		return RsaKeyLoader.load(resourceLoader.getResource(privateLocation), resourceLoader.getResource(publicLocation));
	}

	@Bean
	JwtEncoder jwtEncoder(RsaKeyMaterial keys) {
		return NimbusJwtEncoder.withKeyPair(keys.publicKey(), keys.privateKey())
				.algorithm(SignatureAlgorithm.RS256)
				.build();
	}

	@Bean
	JwtDecoder jwtDecoder(RsaKeyMaterial keys, JwtRevocationValidator revocationValidator,
			@Value("${app.security.jwt.issuer}") String issuer, Clock clock) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(keys.publicKey())
				.signatureAlgorithm(SignatureAlgorithm.RS256)
				.build();
		JwtTimestampValidator timestampValidator = new JwtTimestampValidator(Duration.ZERO);
		timestampValidator.setClock(clock);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(List.of(
				timestampValidator,
				new JwtIssuerValidator(issuer),
				expirationBoundaryValidator(clock),
				new JwtClaimsValidator(),
				revocationValidator)));
		return decoder;
	}

	private OAuth2TokenValidator<Jwt> expirationBoundaryValidator(Clock clock) {
		OAuth2Error expiredToken = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
				"The JWT has expired", null);
		return jwt -> {
			Instant expiresAt = jwt.getExpiresAt();
			return expiresAt != null && !clock.instant().isBefore(expiresAt)
					? OAuth2TokenValidatorResult.failure(expiredToken)
					: OAuth2TokenValidatorResult.success();
		};
	}

	@Bean
	Clock systemUtcClock() {
		return Clock.systemUTC();
	}
}
