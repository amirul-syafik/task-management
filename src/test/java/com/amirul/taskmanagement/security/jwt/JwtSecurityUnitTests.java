package com.amirul.taskmanagement.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.math.BigInteger;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.security.AuthenticatedUser;
import com.amirul.taskmanagement.security.TestRsaKeys;
import com.amirul.taskmanagement.user.UserRepository;

class JwtSecurityUnitTests {

	private static final String ISSUER = "https://task-management-test";
	private static final Instant NOW = Instant.now().minusSeconds(1).truncatedTo(ChronoUnit.SECONDS);

	@Test
	void issuesRs256TokenWithRequiredClaimsAndFifteenMinuteLifetime() {
		JwtEncoder encoder = encoder(TestRsaKeys.KEY_PAIR);
		JwtTokenService tokenService = new JwtTokenService(encoder,
				Clock.fixed(NOW, ZoneOffset.UTC), ISSUER);
		UUID userId = UUID.randomUUID();

		var tokenResponse = tokenService.issue(new AuthenticatedUser(userId, "alice", "not-used", "ADMIN"));
		Jwt decoded = decoder(TestRsaKeys.KEY_PAIR).decode(tokenResponse.accessToken());

		assertThat(tokenResponse.tokenType()).isEqualTo("Bearer");
		assertThat(tokenResponse.expiresIn()).isEqualTo(900);
		assertThat(decoded.getSubject()).isEqualTo(userId.toString());
		assertThat(decoded.getIssuer().toString()).isEqualTo(ISSUER);
		assertThat(decoded.getIssuedAt()).isEqualTo(NOW);
		assertThat(decoded.getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
		assertThat(UUID.fromString(decoded.getId())).isNotNull();
		assertThat(decoded.getClaimAsString("role")).isEqualTo("ADMIN");
		assertThat(((Number) decoded.getClaim("cv")).longValue()).isZero();
		assertThat(decoded.getHeaders().get("alg")).isEqualTo("RS256");
		assertThat(decoded.getClaims()).doesNotContainKeys("password", "password_hash", "email");
	}

	@Test
	void rejectsInvalidSignatureExpiredAndMalformedTokens() throws Exception {
		JwtDecoder validDecoder = decoder(TestRsaKeys.KEY_PAIR);
		KeyPair otherKeyPair = generateKeyPair();
		String wrongSignature = encode(encoder(otherKeyPair), validClaims(
				UUID.randomUUID().toString(), UUID.randomUUID().toString(), NOW, NOW.plusSeconds(900), "USER"));
		String expired = encode(encoder(TestRsaKeys.KEY_PAIR), validClaims(
				UUID.randomUUID().toString(), UUID.randomUUID().toString(), NOW.minusSeconds(1800), NOW.minusSeconds(900), "USER"));
		String wrongIssuer = encode(encoder(TestRsaKeys.KEY_PAIR), JwtClaimsSet.builder()
				.issuer("different-issuer").subject(UUID.randomUUID().toString())
				.id(UUID.randomUUID().toString()).issuedAt(NOW).expiresAt(NOW.plusSeconds(900))
				.claim("role", "USER").build());

		assertThatThrownBy(() -> validDecoder.decode(wrongSignature)).isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> validDecoder.decode(expired)).isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> validDecoder.decode(wrongIssuer)).isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> validDecoder.decode("not.a.jwt")).isInstanceOf(JwtException.class);
	}

	@Test
	void requiredClaimValidatorRejectsMissingJtiRoleAndInvalidSubject() {
		Jwt missingClaims = Jwt.withTokenValue("signed-token")
				.header("alg", "RS256")
				.issuer(ISSUER)
				.subject("not-a-uuid")
				.issuedAt(NOW)
				.expiresAt(NOW.plusSeconds(900))
				.build();

		OAuth2TokenValidatorResult result = new JwtClaimsValidator().validate(missingClaims);
		assertThat(result.hasErrors()).isTrue();
	}

	@Test
	void revocationValidatorHashesJtiAndRejectsRevokedOrMissingAccounts() {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		UUID userId = UUID.randomUUID();
		String jti = UUID.randomUUID().toString();
		Jwt jwt = jwt(userId, jti);
		when(users.findById(userId)).thenReturn(java.util.Optional.of(new com.amirul.taskmanagement.user.User("alice", "hash", com.amirul.taskmanagement.user.UserRole.USER)));
		when(revokedTokens.existsByJtiHash(JtiHasher.sha256(jti))).thenReturn(true);

		OAuth2TokenValidatorResult revoked = new JwtRevocationValidator(revokedTokens, users).validate(jwt);
		assertThat(revoked.hasErrors()).isTrue();
		verify(revokedTokens).existsByJtiHash(JtiHasher.sha256(jti));

		when(revokedTokens.existsByJtiHash(JtiHasher.sha256(jti))).thenReturn(false);
		when(users.findById(userId)).thenReturn(java.util.Optional.empty());
		assertThat(new JwtRevocationValidator(revokedTokens, users).validate(jwt).hasErrors()).isTrue();
	}

	@Test
	void databaseErrorsFailClosedDuringRevocationValidation() {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		UUID userId = UUID.randomUUID();
		when(users.findById(userId)).thenThrow(new DataAccessResourceFailureException("database unavailable"));

		assertThatThrownBy(() -> new JwtRevocationValidator(revokedTokens, users).validate(jwt(userId, UUID.randomUUID().toString())))
				.isInstanceOf(AuthenticationServiceException.class);
	}

	@Test
	void revocationRepositoryErrorsFailClosed() {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		UUID userId = UUID.randomUUID();
		String jti = UUID.randomUUID().toString();
		when(users.findById(userId)).thenReturn(java.util.Optional.of(new com.amirul.taskmanagement.user.User("alice", "hash", com.amirul.taskmanagement.user.UserRole.USER)));
		when(revokedTokens.existsByJtiHash(JtiHasher.sha256(jti)))
				.thenThrow(new DataAccessResourceFailureException("database unavailable"));

		assertThatThrownBy(() -> new JwtRevocationValidator(revokedTokens, users).validate(jwt(userId, jti)))
				.isInstanceOf(AuthenticationServiceException.class);
	}

	@Test
	void jtiHashIsLowercaseSha256Hex() {
		assertThat(JtiHasher.sha256("abc"))
				.isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
	}

	@Test
	void credentialVersionInvalidatesOnlyTokensForTheChangedAccountAndAcceptsLegacyZero() {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		UUID changedUserId = UUID.randomUUID();
		UUID otherUserId = UUID.randomUUID();
		var changedUser = new com.amirul.taskmanagement.user.User("changed", "old-hash", com.amirul.taskmanagement.user.UserRole.USER);
		changedUser.changePassword("new-hash");
		when(users.findById(changedUserId)).thenReturn(java.util.Optional.of(changedUser));
		when(users.findById(otherUserId)).thenReturn(java.util.Optional.of(
				new com.amirul.taskmanagement.user.User("other", "hash", com.amirul.taskmanagement.user.UserRole.ADMIN)));
		when(revokedTokens.existsByJtiHash(org.mockito.ArgumentMatchers.anyString())).thenReturn(false);

		assertThat(new JwtRevocationValidator(revokedTokens, users)
				.validate(jwt(changedUserId, UUID.randomUUID().toString())).hasErrors()).isTrue();
		assertThat(new JwtRevocationValidator(revokedTokens, users)
				.validate(jwt(otherUserId, UUID.randomUUID().toString())).hasErrors()).isFalse();
	}

	@Test
	void legacyTokenIsAcceptedOnlyAtCredentialVersionZeroAndRejectedAfterPasswordChange() {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		UUID userId = UUID.randomUUID();
		var account = new com.amirul.taskmanagement.user.User("legacy", "old-hash",
				com.amirul.taskmanagement.user.UserRole.USER);
		when(users.findById(userId)).thenReturn(java.util.Optional.of(account));
		when(revokedTokens.existsByJtiHash(org.mockito.ArgumentMatchers.anyString())).thenReturn(false);
		var validator = new JwtRevocationValidator(revokedTokens, users);
		Jwt legacyToken = jwt(userId, UUID.randomUUID().toString());

		assertThat(validator.validate(legacyToken).hasErrors()).isFalse();
		account.changePassword("new-hash");
		assertThat(validator.validate(legacyToken).hasErrors()).isTrue();
		assertThat(validator.validate(jwtWithCredentialVersion(userId, UUID.randomUUID().toString(), 0L)).hasErrors()).isTrue();
		assertThat(validator.validate(jwtWithCredentialVersion(userId, UUID.randomUUID().toString(), 1L)).hasErrors()).isFalse();
	}

	@Test
	void rejectsMalformedNegativeFractionalAndOutOfRangeCredentialVersionClaims() {
		JwtClaimsValidator validator = new JwtClaimsValidator();
		for (Object invalidClaim : new Object[] {
				-1L, 1.5d, 0.0d, "0", BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE) }) {
			assertThat(validator.validate(jwtWithCredentialVersion(UUID.randomUUID(), UUID.randomUUID().toString(), invalidClaim))
					.hasErrors()).as("claim %s should be rejected", invalidClaim).isTrue();
		}
	}

	@Test
	void revocationValidatorSafelyRejectsMalformedCredentialVersionClaims() {
		RevokedTokenRepository revokedTokens = mock(RevokedTokenRepository.class);
		UserRepository users = mock(UserRepository.class);
		Jwt malformed = jwtWithCredentialVersion(UUID.randomUUID(), UUID.randomUUID().toString(), "0");

		assertThat(new JwtRevocationValidator(revokedTokens, users).validate(malformed).hasErrors()).isTrue();
		org.mockito.Mockito.verifyNoInteractions(users, revokedTokens);
	}

	@Test
	void loadsAnExternalPemRsaKeyPairAndRejectsMissingKeyFiles() {
		DefaultResourceLoader resourceLoader = new DefaultResourceLoader();
		RsaKeyMaterial keys = RsaKeyLoader.load(
				resourceLoader.getResource(TestRsaKeys.PEM_FILES.privateUri()),
				resourceLoader.getResource(TestRsaKeys.PEM_FILES.publicUri()));
		assertThat(keys.privateKey().getModulus().bitLength()).isGreaterThanOrEqualTo(2048);
		assertThat(keys.publicKey().getModulus()).isEqualTo(keys.privateKey().getModulus());

		assertThatThrownBy(() -> RsaKeyLoader.load(new ClassPathResource("missing-jwt-private.pem"),
				resourceLoader.getResource(TestRsaKeys.PEM_FILES.publicUri())))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("Unable to load JWT RSA keys");
	}

	private JwtEncoder encoder(KeyPair keyPair) {
		return NimbusJwtEncoder.withKeyPair((RSAPublicKey) keyPair.getPublic(),
				(RSAPrivateKey) keyPair.getPrivate()).algorithm(SignatureAlgorithm.RS256).build();
	}

	private JwtDecoder decoder(KeyPair keyPair) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) keyPair.getPublic())
				.signatureAlgorithm(SignatureAlgorithm.RS256).build();
		decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
		return decoder;
	}

	private String encode(JwtEncoder encoder, JwtClaimsSet claims) {
		return encoder.encode(JwtEncoderParameters.from(
				org.springframework.security.oauth2.jwt.JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
				.getTokenValue();
	}

	private JwtClaimsSet validClaims(String subject, String jti, Instant issuedAt, Instant expiresAt, String role) {
		return JwtClaimsSet.builder().issuer(ISSUER).subject(subject).id(jti).issuedAt(issuedAt)
				.expiresAt(expiresAt).claim("role", role).build();
	}

	private Jwt jwt(UUID userId, String jti) {
		return Jwt.withTokenValue("not-persisted")
				.header("alg", "RS256")
				.issuer(ISSUER)
				.subject(userId.toString())
				.claim("jti", jti)
				.issuedAt(NOW)
				.expiresAt(NOW.plusSeconds(900))
				.claim("role", "USER")
				.build();
	}

	private Jwt jwtWithCredentialVersion(UUID userId, String jti, Object credentialVersion) {
		return Jwt.withTokenValue("not-persisted")
				.header("alg", "RS256")
				.issuer(ISSUER)
				.subject(userId.toString())
				.claim("jti", jti)
				.issuedAt(NOW)
				.expiresAt(NOW.plusSeconds(900))
				.claim("role", "USER")
				.claim("cv", credentialVersion)
				.build();
	}

	private KeyPair generateKeyPair() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		return generator.generateKeyPair();
	}
}
