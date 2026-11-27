package com.amirul.taskmanagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;

import org.flywaydb.core.Flyway;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.amirul.taskmanagement.security.RevokedToken;
import com.amirul.taskmanagement.security.RevokedTokenRepository;
import com.amirul.taskmanagement.security.TestRsaKeys;
import com.amirul.taskmanagement.security.jwt.JtiHasher;
import com.amirul.taskmanagement.auth.service.AuthenticationService;
import com.amirul.taskmanagement.task.Task;
import com.amirul.taskmanagement.task.TaskPriority;
import com.amirul.taskmanagement.task.TaskRepository;
import com.amirul.taskmanagement.task.TaskStatus;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TaskManagementApplicationTests {

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

	@DynamicPropertySource
	static void configureDatabase(DynamicPropertyRegistry properties) {
		properties.add("DB_URL", POSTGRES::getJdbcUrl);
		properties.add("DB_USERNAME", POSTGRES::getUsername);
		properties.add("DB_PASSWORD", POSTGRES::getPassword);
		properties.add("JWT_PRIVATE_KEY_FILE", () -> TestRsaKeys.PEM_FILES.privateUri());
		properties.add("JWT_PUBLIC_KEY_FILE", () -> TestRsaKeys.PEM_FILES.publicUri());
	}

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TaskRepository taskRepository;

	@Autowired
	private RevokedTokenRepository revokedTokenRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private Flyway flyway;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtDecoder jwtDecoder;

	@Autowired
	private AuthenticationService authenticationService;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoadsAndFlywayMigrationsAreApplied() {
		assertThat(flyway.info().applied()).extracting(migration -> migration.getVersion().getVersion())
				.contains("1", "2", "3");
	}

	@Test
	void mapsEntitiesAndSupportsUserTaskAndRevocationQueries() {
		assertThatNullPointerException().isThrownBy(() -> taskRepository.searchForUser(null, null, null, null, null,
				PageRequest.of(0, 10)));

		String suffix = UUID.randomUUID().toString();
		User creator = userRepository.saveAndFlush(new User("creator-" + suffix, "not-a-real-password", UserRole.USER));
		User assignee = userRepository.saveAndFlush(new User("assignee-" + suffix, "not-a-real-password", UserRole.ADMIN));
		User unrelated = userRepository.saveAndFlush(new User("unrelated-" + suffix, "not-a-real-password", UserRole.USER));

		assertThat(userRepository.findByUsername(creator.getUsername())).contains(creator);

		Instant dueDate = OffsetDateTime.parse("2026-12-15T10:30:00+08:00").toInstant();
		Task assigned = taskRepository.saveAndFlush(new Task("assigned task", "description", TaskStatus.IN_PROGRESS,
				TaskPriority.HIGH, creator, assignee, dueDate));
		Task unrelatedTask = taskRepository.saveAndFlush(new Task("matching unrelated task", null,
				TaskStatus.IN_PROGRESS, TaskPriority.HIGH, unrelated, null, dueDate));

		assertThat(taskRepository.findById(assigned.getId()).orElseThrow().getDueDate()).isEqualTo(dueDate);

		var visible = taskRepository.searchForUser(assignee.getId(), TaskStatus.IN_PROGRESS, TaskPriority.HIGH,
				dueDate.minusSeconds(1), dueDate.plusSeconds(1),
				PageRequest.of(0, 1, Sort.by("createdAt").descending()));
		assertThat(visible.getTotalElements()).isEqualTo(1);
		assertThat(visible.getContent()).extracting(Task::getId).containsExactly(assigned.getId());
		assertThat(taskRepository.searchForUser(creator.getId(), null, null, null, null, PageRequest.of(0, 10))
				.getTotalElements()).isEqualTo(1L);
		assertThat(taskRepository.findById(unrelatedTask.getId())).isPresent();

		var adminSearch = taskRepository.searchAllForAdmin(TaskStatus.IN_PROGRESS, TaskPriority.HIGH,
				dueDate.minusSeconds(1), dueDate.plusSeconds(1), PageRequest.of(0, 1));
		assertThat(adminSearch.getTotalElements()).isEqualTo(2);
		assertThat(adminSearch.getTotalPages()).isEqualTo(2);

		String jtiHash = UUID.randomUUID().toString().replace("-", "")
				+ UUID.randomUUID().toString().replace("-", "");
		RevokedToken revokedToken = revokedTokenRepository.saveAndFlush(
				new RevokedToken(jtiHash, java.time.Instant.now().plusSeconds(600)));
		assertThat(revokedTokenRepository.existsByJtiHash(revokedToken.getJtiHash())).isTrue();
	}

	@Test
	void postgresEnforcesUsernameEnumAndForeignKeyConstraints() {
		String username = "constraint-" + UUID.randomUUID();
		userRepository.saveAndFlush(new User(username, "not-a-real-password", UserRole.USER));
		assertThatThrownBy(() -> userRepository.saveAndFlush(new User(username, "not-a-real-password", UserRole.ADMIN)))
				.isInstanceOf(DataIntegrityViolationException.class);

		assertThatThrownBy(() -> jdbcTemplate.update(
				"INSERT INTO users (id, username, password_hash, role, created_at, updated_at) VALUES (?, ?, ?, ?, now(), now())",
				UUID.randomUUID(), " NonCanonical-" + UUID.randomUUID() + " ", "x".repeat(60), "USER"))
				.isInstanceOf(DataIntegrityViolationException.class);

		assertThatThrownBy(() -> jdbcTemplate.update(
				"INSERT INTO users (id, username, password_hash, role, created_at, updated_at) VALUES (?, ?, ?, ?, now(), now())",
				UUID.randomUUID(), "invalid-role-" + UUID.randomUUID(), "x".repeat(60), "OWNER"))
				.isInstanceOf(DataIntegrityViolationException.class);

		assertThatThrownBy(() -> jdbcTemplate.update(
				"INSERT INTO tasks (id, title, status, priority, created_by, created_at, updated_at, version) VALUES (?, ?, ?, ?, ?, now(), now(), 0)",
				UUID.randomUUID(), "bad foreign key", "PENDING", "LOW", UUID.randomUUID()))
				.isInstanceOf(DataIntegrityViolationException.class);

		User validUser = userRepository.findByUsername(username).orElseThrow();
		assertThatThrownBy(() -> jdbcTemplate.update(
				"INSERT INTO tasks (id, title, status, priority, created_by, created_at, updated_at, version) VALUES (?, ?, ?, ?, ?, now(), now(), 0)",
				UUID.randomUUID(), "bad status", "BLOCKED", "LOW", validUser.getId()))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void storesAndLooksUpUsernamesInCanonicalFormAndEnforcesCanonicalUniqueness() {
		String suffix = UUID.randomUUID().toString();
		User saved = userRepository.saveAndFlush(new User("  AmIrUl-" + suffix + "  ", "not-a-real-password", UserRole.USER));
		String canonicalUsername = ("amirul-" + suffix).toLowerCase(java.util.Locale.ROOT);

		assertThat(saved.getUsername()).isEqualTo(canonicalUsername);
		assertThat(userRepository.findByUsername(" AMIRUL-" + suffix + " ")).contains(saved);
		assertThat(userRepository.existsByUsername(" Amirul-" + suffix + " ")).isTrue();
		assertThatThrownBy(() -> userRepository.saveAndFlush(
				new User("AmIrUl-" + suffix, "another-test-password", UserRole.USER)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void logsInWithNormalizedUsernameAndReturnsSafeProfileAndExpectedJwtClaims() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String password = "local-test-password-" + suffix;
		User user = userRepository.saveAndFlush(
				new User("  LoGin-" + suffix + "  ", passwordEncoder.encode(password), UserRole.ADMIN));

		String token = login(" LOGIN-" + suffix + " ", password);
		Jwt jwt = jwtDecoder.decode(token);
		assertThat(jwt.getSubject()).isEqualTo(user.getId().toString());
		assertThat(jwt.getClaimAsString("role")).isEqualTo("ADMIN");
		assertThat(jwt.getIssuer().toString()).isEqualTo("https://task-management-api");
		assertThat(jwt.getExpiresAt()).isEqualTo(jwt.getIssuedAt().plusSeconds(900));

		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.username").value(user.getUsername()))
				.andExpect(jsonPath("$.role").value("ADMIN"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist())
				.andExpect(jsonPath("$.password_hash").doesNotExist());
		assertThat(passwordEncoder.matches(password, user.getPasswordHash())).isTrue();
	}

	@Test
	void returnsAUserProfileWithUserRole() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String password = "user-profile-password-" + suffix;
		User user = userRepository.saveAndFlush(
				new User("profile-user-" + suffix, passwordEncoder.encode(password), UserRole.USER));
		String token = login(user.getUsername(), password);

		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId().toString()))
				.andExpect(jsonPath("$.role").value("USER"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist());
	}

	@Test
	void adminCanListAndCreateSafeUserAccountsButUsersCannotEnumerateOrCreateThem() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String adminPassword = "admin-account-password-" + suffix;
		String userPassword = "member-account-password-" + suffix;
		User admin = userRepository.saveAndFlush(new User("directory-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		User member = userRepository.saveAndFlush(new User("directory-member-" + suffix,
				passwordEncoder.encode(userPassword), UserRole.USER));
		String adminToken = login(admin.getUsername(), adminPassword);
		String memberToken = login(member.getUsername(), userPassword);

		mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").exists())
				.andExpect(jsonPath("$.content[0].username").exists())
				.andExpect(jsonPath("$.content[0].role").exists())
				.andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
		mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + memberToken))
				.andExpect(status().isForbidden());
		String assignableResponse = mockMvc.perform(get("/api/v1/users/assignable").header("Authorization", "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].role").doesNotExist())
				.andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
				.andExpect(jsonPath("$.content[0].createdAt").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<java.util.List<String>>read(assignableResponse, "$.content[*].username"))
				.contains(member.getUsername());
		String adminAssignableResponse = mockMvc.perform(get("/api/v1/users/assignable")
				.header("Authorization", "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<java.util.List<String>>read(adminAssignableResponse, "$.content[*].id"))
				.doesNotContain(admin.getId().toString());
		String filteredAssignableResponse = mockMvc.perform(get("/api/v1/users/assignable")
				.header("Authorization", "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].role").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<java.util.List<String>>read(filteredAssignableResponse, "$.content[*].id"))
				.doesNotContain(member.getId().toString());
		assertThat(JsonPath.<Integer>read(filteredAssignableResponse, "$.totalElements"))
				.isEqualTo(Math.toIntExact(userRepository.count() - 1));
		mockMvc.perform(get("/api/v1/users/assignable")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/users").header("Authorization", "Bearer " + memberToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"forbidden-" + suffix + "\",\"password\":\"long-enough-password-" + suffix + "\",\"role\":\"ADMIN\"}"))
				.andExpect(status().isForbidden());

		String createdUsername = "  New-Employee-" + suffix + "  ";
		String createBody = "{\"username\":\"" + createdUsername
				+ "\",\"password\":\"new-account-password-" + suffix + "\"}";
		String response = mockMvc.perform(post("/api/v1/users").header("Authorization", "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON).content(createBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.username").value(createdUsername.strip().toLowerCase(java.util.Locale.ROOT)))
				.andExpect(jsonPath("$.role").value("USER"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		UUID createdId = UUID.fromString(JsonPath.read(response, "$.id"));
		User created = userRepository.findById(createdId).orElseThrow();
		assertThat(created.getRole()).isEqualTo(UserRole.USER);
		assertThat(passwordEncoder.matches("new-account-password-" + suffix, created.getPasswordHash())).isTrue();
		assertThat(created.getPasswordHash()).isNotEqualTo("new-account-password-" + suffix);
		String createdAdminPassword = "new-admin-password-" + suffix;
		String adminResponse = mockMvc.perform(post("/api/v1/users").header("Authorization", "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"new-admin-" + suffix + "\",\"password\":\"" + createdAdminPassword
						+ "\",\"role\":\"ADMIN\"}"))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("ADMIN"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		User createdAdmin = userRepository.findById(UUID.fromString(JsonPath.read(adminResponse, "$.id"))).orElseThrow();
		assertThat(createdAdmin.getRole()).isEqualTo(UserRole.ADMIN);
		assertThat(passwordEncoder.matches(createdAdminPassword, createdAdmin.getPasswordHash())).isTrue();

		mockMvc.perform(post("/api/v1/users").header("Authorization", "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"NEW-EMPLOYEE-" + suffix + "\",\"password\":\"another-account-password-" + suffix + "\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("A user with this username already exists"));
	}

	@Test
	void temporaryAccountsMustChangePasswordAndChangingItInvalidatesOnlyTheirTokens() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String adminPassword = "password-admin-" + suffix;
		String peerPassword = "password-peer-" + suffix;
		String temporaryPassword = "temporary-pass-123";
		String permanentPassword = "permanent-pass-456";
		User admin = userRepository.saveAndFlush(new User("password-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		User peer = userRepository.saveAndFlush(new User("password-peer-" + suffix,
				passwordEncoder.encode(peerPassword), UserRole.USER));
		String adminToken = login(admin.getUsername(), adminPassword);
		String peerToken = login(peer.getUsername(), peerPassword);
		String userName = "provisioned-user-" + suffix;

		mockMvc.perform(post("/api/v1/users").header("Authorization", "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + userName + "\",\"password\":\"" + temporaryPassword + "\",\"role\":\"USER\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.passwordHash").doesNotExist());
		User provisioned = userRepository.findByCanonicalUsername(userName).orElseThrow();
		assertThat(provisioned.isPasswordChangeRequired()).isTrue();
		String temporaryToken = login(userName, temporaryPassword);
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + temporaryToken))
				.andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(true));
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + temporaryToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
		mockMvc.perform(post("/api/v1/auth/change-password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"" + temporaryPassword + "\",\"newPassword\":\"" + permanentPassword + "\"}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + temporaryToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"wrong-current-password\",\"newPassword\":\"" + permanentPassword + "\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
		mockMvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + temporaryToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"" + temporaryPassword + "\",\"newPassword\":\"" + temporaryPassword + "\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_UNCHANGED"));
		mockMvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + temporaryToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"" + temporaryPassword + "\",\"newPassword\":\"short\"}"))
				.andExpect(status().isBadRequest());
		assertThat(userRepository.findById(provisioned.getId()).orElseThrow().isPasswordChangeRequired()).isTrue();

		mockMvc.perform(post("/api/v1/auth/change-password").header("Authorization", "Bearer " + temporaryToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"" + temporaryPassword + "\",\"newPassword\":\"" + permanentPassword
						+ "\",\"userId\":\"" + admin.getId() + "\",\"username\":\"" + admin.getUsername()
						+ "\",\"role\":\"ADMIN\"}"))
				.andExpect(status().isNoContent()).andExpect(content().string(""));
		assertThat(userRepository.findById(provisioned.getId()).orElseThrow().isPasswordChangeRequired()).isFalse();
		assertThat(userRepository.findById(provisioned.getId()).orElseThrow().getCredentialVersion()).isEqualTo(1L);
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + temporaryToken))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + peerToken))
				.andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(false));
		mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + userName + "\",\"password\":\"" + temporaryPassword + "\"}"))
				.andExpect(status().isUnauthorized());
		String permanentToken = login(userName, permanentPassword);
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + permanentToken))
				.andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(false));
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + permanentToken))
				.andExpect(status().isOk());

		String adminTemporaryPassword = "temporary-admin-123";
		String createdAdminName = "provisioned-admin-" + suffix;
		mockMvc.perform(post("/api/v1/users").header("Authorization", "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + createdAdminName + "\",\"password\":\"" + adminTemporaryPassword + "\",\"role\":\"ADMIN\"}"))
				.andExpect(status().isCreated());
		String createdAdminToken = login(createdAdminName, adminTemporaryPassword);
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + createdAdminToken))
				.andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(true));
		mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + createdAdminToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
	}

	@Test
	void passwordChangeMigrationDefaultsPreserveLegacyAccountAccess() throws Exception {
		String suffix = UUID.randomUUID().toString();
		UUID id = UUID.randomUUID();
		String username = "legacy-password-state-" + suffix;
		String password = "legacy-password-123";
		jdbcTemplate.update("INSERT INTO users (id, username, password_hash, role, created_at, updated_at) "
				+ "VALUES (?, ?, ?, 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
				id, username, passwordEncoder.encode(password));
		User migrated = userRepository.findById(id).orElseThrow();
		assertThat(migrated.isPasswordChangeRequired()).isFalse();
		assertThat(migrated.getCredentialVersion()).isZero();
		String token = login(username, password);
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
				.andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(false));
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token))
				.andExpect(status().isOk());
	}

	@Test
	void invalidPasswordAndUnknownUsernameReturnTheSameUnauthorizedProblem() throws Exception {
		String username = "login-failure-" + UUID.randomUUID();
		userRepository.saveAndFlush(new User(username, passwordEncoder.encode("correct-password"), UserRole.USER));

		String invalidPassword = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"" + username + "\",\"password\":\"wrong-password\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.detail").value("Invalid username or password"))
				.andReturn().getResponse().getContentAsString();

		String unknownUsername = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"missing-" + UUID.randomUUID() + "\",\"password\":\"wrong-password\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.detail").value("Invalid username or password"))
				.andReturn().getResponse().getContentAsString();

		assertThat(invalidPassword).isEqualTo(unknownUsername);
	}

	@Test
	void missingMalformedAndRevokedBearerTokensAreRejectedAndLogoutIsIdempotentInStorage() throws Exception {
		mockMvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer malformed"))
				.andExpect(status().isUnauthorized());

		String suffix = UUID.randomUUID().toString();
		String password = "logout-password-" + suffix;
		userRepository.saveAndFlush(new User("logout-" + suffix, passwordEncoder.encode(password), UserRole.USER));
		String rawToken = login("logout-" + suffix, password);
		Jwt jwt = jwtDecoder.decode(rawToken);
		String hashedJti = JtiHasher.sha256(jwt.getId());

		mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + rawToken))
				.andExpect(status().isNoContent());
		assertThat(revokedTokenRepository.existsByJtiHash(hashedJti)).isTrue();
		assertThat(revokedTokenRepository.existsByJtiHash(rawToken)).isFalse();
		authenticationService.logout(jwt);
		authenticationService.logout(jwt);

		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + rawToken))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + rawToken))
				.andExpect(status().isUnauthorized());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM revoked_tokens WHERE jti_hash = ?", Long.class, hashedJti))
				.isEqualTo(1L);
	}

	@Test
	void invalidLoginRequestIsRejectedWithBadRequest() throws Exception {
		mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\" \",\"password\":\"\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void adminAndUserCanCreateTasksWithCreatorAndDefaultsControlledByTheServer() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String adminPassword = "task-admin-password-" + suffix;
		String userPassword = "task-user-password-" + suffix;
		User admin = userRepository.saveAndFlush(new User("task-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		User user = userRepository.saveAndFlush(new User("task-user-" + suffix,
				passwordEncoder.encode(userPassword), UserRole.USER));
		String adminToken = login(admin.getUsername(), adminPassword);
		String userToken = login(user.getUsername(), userPassword);
		String dueDate = "2027-03-10T12:00:00+08:00";

		mockMvc.perform(post("/api/v1/tasks")
				.header("Authorization", "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Admin task\",\"description\":\"created by admin\","
						+ "\"priority\":\"MEDIUM\",\"dueDate\":\"" + dueDate + "\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.title").value("Admin task"))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.priority").value("MEDIUM"))
				.andExpect(jsonPath("$.createdBy").value(admin.getId().toString()))
				.andExpect(jsonPath("$.assignedTo").doesNotExist())
				.andExpect(jsonPath("$.dueDate").value("2027-03-10T04:00:00Z"));

		String spoofedId = UUID.randomUUID().toString();
		mockMvc.perform(post("/api/v1/tasks")
				.header("Authorization", "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"User task\",\"description\":null,\"priority\":\"HIGH\","
						+ "\"dueDate\":\"" + dueDate + "\",\"id\":\"" + spoofedId + "\",\"version\":99,"
						+ "\"createdBy\":\"" + admin.getId() + "\",\"assignedTo\":\"" + admin.getId() + "\","
						+ "\"createdAt\":\"2000-01-01T00:00:00Z\",\"updatedAt\":\"2000-01-01T00:00:00Z\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(org.hamcrest.Matchers.not(spoofedId)))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.createdBy").value(user.getId().toString()))
				.andExpect(jsonPath("$.assignedTo").doesNotExist())
				.andExpect(jsonPath("$.version").value(0))
				.andExpect(jsonPath("$.createdAt").value(org.hamcrest.Matchers.not("2000-01-01T00:00:00Z")));
	}

	@Test
	void existingAdminTokenDoesNotRetainAdminAccessAfterDatabaseRoleDemotion() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String adminPassword = "demotion-admin-" + suffix;
		User admin = userRepository.saveAndFlush(new User("demotion-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String oldAdminToken = login(admin.getUsername(), adminPassword);

		jdbcTemplate.update("UPDATE users SET role = 'USER' WHERE id = ?", admin.getId());

		mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + oldAdminToken))
				.andExpect(status().isForbidden());
		assertThat(jwtDecoder.decode(oldAdminToken).getClaimAsString("role")).isEqualTo("ADMIN");
	}

	@Test
	void userAndAdminTaskListingAndViewingRespectVisibilityFiltersAndPagination() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String alicePassword = "task-alice-password-" + suffix;
		String bobPassword = "task-bob-password-" + suffix;
		String adminPassword = "task-list-admin-password-" + suffix;
		User alice = userRepository.saveAndFlush(new User("task-alice-" + suffix,
				passwordEncoder.encode(alicePassword), UserRole.USER));
		User bob = userRepository.saveAndFlush(new User("task-bob-" + suffix,
				passwordEncoder.encode(bobPassword), UserRole.USER));
		User admin = userRepository.saveAndFlush(new User("task-list-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String aliceToken = login(alice.getUsername(), alicePassword);
		String adminToken = login(admin.getUsername(), adminPassword);
		Instant dueDate = Instant.parse("2027-03-10T04:00:00Z");
		Task created = taskRepository.saveAndFlush(new Task("a-created-" + suffix, null,
				TaskStatus.IN_PROGRESS, TaskPriority.HIGH, alice, null, dueDate));
		Task assigned = taskRepository.saveAndFlush(new Task("b-assigned-" + suffix, null,
				TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bob, alice, dueDate));
		Task unrelated = taskRepository.saveAndFlush(new Task("c-unrelated-" + suffix, null,
				TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bob, null, dueDate));
		taskRepository.saveAndFlush(new Task("out-of-filter-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, alice, null, dueDate.plusSeconds(86_400)));

		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + aliceToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[*].id").value(org.hamcrest.Matchers.containsInAnyOrder(
						created.getId().toString(), assigned.getId().toString())));

		mockMvc.perform(get("/api/v1/tasks")
				.header("Authorization", "Bearer " + aliceToken)
				.param("status", "IN_PROGRESS")
				.param("priority", "HIGH")
				.param("dueDateFrom", "2027-03-10T03:59:59Z")
				.param("dueDateTo", "2027-03-10T04:00:01Z")
				.param("page", "0")
				.param("size", "1")
				.param("sort", "title,asc"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(created.getId().toString()));

		mockMvc.perform(get("/api/v1/tasks")
				.header("Authorization", "Bearer " + aliceToken)
				.param("status", "IN_PROGRESS")
				.param("priority", "HIGH")
				.param("dueDateFrom", "2027-03-10T03:59:59Z")
				.param("dueDateTo", "2027-03-10T04:00:01Z")
				.param("page", "1")
				.param("size", "1")
				.param("sort", "title,asc"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(assigned.getId().toString()));

		mockMvc.perform(get("/api/v1/tasks")
				.header("Authorization", "Bearer " + adminToken)
				.param("status", "IN_PROGRESS")
				.param("priority", "HIGH")
				.param("dueDateFrom", "2027-03-10T03:59:59Z")
				.param("dueDateTo", "2027-03-10T04:00:01Z"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.content[*].id").value(org.hamcrest.Matchers.containsInAnyOrder(
						created.getId().toString(), assigned.getId().toString(), unrelated.getId().toString())));

		mockMvc.perform(get("/api/v1/tasks/{id}", created.getId())
				.header("Authorization", "Bearer " + aliceToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(created.getId().toString()));
		mockMvc.perform(get("/api/v1/tasks/{id}", assigned.getId())
				.header("Authorization", "Bearer " + aliceToken))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/tasks/{id}", unrelated.getId())
				.header("Authorization", "Bearer " + aliceToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Task not found"));
		mockMvc.perform(get("/api/v1/tasks/{id}", unrelated.getId())
				.header("Authorization", "Bearer " + adminToken))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/tasks/{id}", UUID.randomUUID())
				.header("Authorization", "Bearer " + aliceToken))
				.andExpect(status().isNotFound());
	}

	@Test
	void taskRequestsRejectInvalidBodiesAndQueryParametersWithBadRequest() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String password = "task-validation-password-" + suffix;
		User user = userRepository.saveAndFlush(new User("task-validation-" + suffix,
				passwordEncoder.encode(password), UserRole.USER));
		String token = login(user.getUsername(), password);
		String base = "\"priority\":\"LOW\",\"dueDate\":\"2027-03-10T12:00:00+08:00\"";

		mockMvc.perform(post("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"  \"," + base + "}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"" + "x".repeat(201) + "\"," + base + "}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Valid title\",\"description\":\""
						+ "x".repeat(10_001) + "\"," + base + "}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.title").value("Bad Request"))
				.andExpect(jsonPath("$.detail").value("Request validation failed"));
		mockMvc.perform(post("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Valid title\",\"priority\":\"INVALID\"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Valid title\",\"priority\":\"LOW\","
						+ "\"dueDate\":\"2027-03-10T12:00:00\"}"))
				.andExpect(status().isBadRequest());

		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token).param("page", "-1"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.param("page", "0").param("size", "20"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.param("page", "1000").param("size", "100"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.param("page", "1001").param("size", "100"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token)
				.param("page", Integer.toString(Integer.MAX_VALUE)).param("size", "100"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token).param("size", "0"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token).param("size", "-1"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token).param("size", "101"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token).param("sort", "createdBy,asc"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + token).param("status", "INVALID"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void oversizedJsonBodyIsRejectedBeforeAuthenticationOrControllerDispatch() throws Exception {
		mockMvc.perform(post("/api/v1/tasks")
				.contentType(MediaType.APPLICATION_JSON)
				.content(new byte[com.amirul.taskmanagement.security.http.JsonRequestBodyLimitFilter.MAX_BODY_BYTES + 1]))
				.andExpect(status().isPayloadTooLarge())
				.andExpect(jsonPath("$.title").value("Payload Too Large"))
				.andExpect(jsonPath("$.detail").value("Request body exceeds the maximum allowed size"));
	}

	@Test
	void taskUpdateAndAssignmentEnforceRoleAndResourceAuthorization() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String alicePassword = "phase3b-alice-" + suffix;
		String bobPassword = "phase3b-bob-" + suffix;
		String adminPassword = "phase3b-admin-" + suffix;
		User alice = userRepository.saveAndFlush(new User("phase3b-alice-" + suffix,
				passwordEncoder.encode(alicePassword), UserRole.USER));
		User bob = userRepository.saveAndFlush(new User("phase3b-bob-" + suffix,
				passwordEncoder.encode(bobPassword), UserRole.USER));
		User admin = userRepository.saveAndFlush(new User("phase3b-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String aliceToken = login(alice.getUsername(), alicePassword);
		String bobToken = login(bob.getUsername(), bobPassword);
		String adminToken = login(admin.getUsername(), adminPassword);
		Task ownTask = taskRepository.saveAndFlush(new Task("own-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, alice, null, null));
		Task assignedTask = taskRepository.saveAndFlush(new Task("assigned-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, bob, alice, null));
		Task unrelatedTask = taskRepository.saveAndFlush(new Task("unrelated-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, bob, null, null));
		String updateBody = "{\"title\":\"Updated task\",\"description\":null,\"priority\":\"HIGH\","
				+ "\"dueDate\":\"2027-03-10T12:00:00+08:00\"}";

		mockMvc.perform(put("/api/v1/tasks/{id}", ownTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(updateBody))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
				.andExpect(jsonPath("$.title").value("Updated task"));
		mockMvc.perform(put("/api/v1/tasks/{id}", assignedTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(updateBody))
				.andExpect(status().isOk());
		mockMvc.perform(put("/api/v1/tasks/{id}", unrelatedTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(updateBody))
				.andExpect(status().isNotFound());
		mockMvc.perform(put("/api/v1/tasks/{id}", UUID.randomUUID())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(updateBody))
				.andExpect(status().isNotFound());
		mockMvc.perform(put("/api/v1/tasks/{id}", unrelatedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(updateBody))
				.andExpect(status().isOk());

		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"1\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + alice.getId() + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.assignedTo").value(alice.getId().toString()))
				.andExpect(jsonPath("$.createdBy").value(alice.getId().toString()))
				.andExpect(jsonPath("$.status").value("PENDING"));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"2\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + bob.getId() + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.assignedTo").value(bob.getId().toString()));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"3\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.assignedTo").doesNotExist());
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", ownTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"4\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"5\""));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"5\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"unexpected\":null}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"5\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + UUID.randomUUID() + "\"}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Assignee not found"));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", UUID.randomUUID())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isNotFound());
		assertThat(taskRepository.findById(ownTask.getId()).orElseThrow().getCreatedBy().getId())
				.isEqualTo(alice.getId());
	}

	@Test
	void taskAssignmentIsAllowedOnlyWhilePendingAndLockedAcrossStatusChanges() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String alicePassword = "assignment-owner-" + suffix;
		String bobPassword = "assignment-member-" + suffix;
		String adminPassword = "assignment-admin-" + suffix;
		User alice = userRepository.saveAndFlush(new User("assignment-owner-" + suffix,
				passwordEncoder.encode(alicePassword), UserRole.USER));
		User bob = userRepository.saveAndFlush(new User("assignment-member-" + suffix,
				passwordEncoder.encode(bobPassword), UserRole.USER));
		User admin = userRepository.saveAndFlush(new User("assignment-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String aliceToken = login(alice.getUsername(), alicePassword);
		String bobToken = login(bob.getUsername(), bobPassword);
		String adminToken = login(admin.getUsername(), adminPassword);
		Task task = taskRepository.saveAndFlush(new Task("assignment-lock-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.MEDIUM, alice, null, null));

		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + bob.getId() + "\"}"))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
				.andExpect(jsonPath("$.assignedToUsername").value(bob.getUsername()));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + bobToken).header("If-Match", "\"1\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isConflict());
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"1\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + admin.getId() + "\"}"))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"2\""));
		mockMvc.perform(get("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + bobToken))
				.andExpect(status().isNotFound());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", task.getId())
				.header("Authorization", "Bearer " + bobToken).header("If-Match", "\"2\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"))
				.andExpect(status().isNotFound());
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"2\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + alice.getId() + "\"}"))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"3\""));

		mockMvc.perform(patch("/api/v1/tasks/{id}/status", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"3\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"4\""));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"4\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":\"" + bob.getId() + "\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("Task assignment is locked because work has started"));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"4\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isConflict());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", task.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"4\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"5\""));
		mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"5\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TASK_COMPLETED_READ_ONLY"));
	}

	@Test
	void taskUpdateValidatesInputsIgnoresProtectedFieldsAndRejectsStaleVersions() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String password = "phase3b-validation-" + suffix;
		User user = userRepository.saveAndFlush(new User("phase3b-validation-" + suffix,
				passwordEncoder.encode(password), UserRole.USER));
		String token = login(user.getUsername(), password);
		User originalAssignee = userRepository.saveAndFlush(new User("phase3b-assignee-" + suffix,
				passwordEncoder.encode("irrelevant-password"), UserRole.USER));
		Task task = taskRepository.saveAndFlush(new Task("Original", "Original description",
				TaskStatus.IN_PROGRESS, TaskPriority.LOW, user, originalAssignee, null));
		String base = "\"description\":null,\"priority\":\"HIGH\",\"dueDate\":null";

		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"  \"," + base + "}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"" + "x".repeat(201) + "\"," + base + "}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Valid\",\"description\":\"" + "x".repeat(10_001) + "\","
						+ "\"priority\":\"HIGH\",\"dueDate\":null}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Valid\",\"description\":null,\"priority\":\"INVALID\"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Valid\",\"description\":null,\"priority\":\"LOW\","
						+ "\"dueDate\":\"2027-03-10T12:00:00\"}"))
				.andExpect(status().isBadRequest());

		String spoofedId = UUID.randomUUID().toString();
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Updated\",\"description\":null,\"priority\":\"HIGH\","
						+ "\"dueDate\":null,\"id\":\"" + spoofedId + "\",\"createdBy\":\"" + spoofedId
						+ "\",\"assignedTo\":null,\"status\":\"COMPLETED\",\"version\":99,"
						+ "\"createdAt\":\"2000-01-01T00:00:00Z\",\"updatedAt\":\"2000-01-01T00:00:00Z\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(task.getId().toString()))
				.andExpect(jsonPath("$.createdBy").value(user.getId().toString()))
				.andExpect(jsonPath("$.assignedTo").value(originalAssignee.getId().toString()))
				.andExpect(jsonPath("$.status").value("IN_PROGRESS")).andExpect(jsonPath("$.version").value(1));
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Stale\",\"description\":null,\"priority\":\"LOW\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("The task has changed; retrieve the latest version and retry"));
		mockMvc.perform(put("/api/v1/tasks/{id}", task.getId()).header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"No precondition\",\"description\":null,\"priority\":\"LOW\"}"))
				.andExpect(status().isPreconditionRequired());
	}

	@Test
	void taskStatusEndpointEnforcesTransitionsVisibilityPreconditionsAndVersions() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String userPassword = "phase3c-user-" + suffix;
		String adminPassword = "phase3c-admin-" + suffix;
		User user = userRepository.saveAndFlush(new User("phase3c-user-" + suffix,
				passwordEncoder.encode(userPassword), UserRole.USER));
		User other = userRepository.saveAndFlush(new User("phase3c-other-" + suffix,
				passwordEncoder.encode("other-password-" + suffix), UserRole.USER));
		User admin = userRepository.saveAndFlush(new User("phase3c-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String userToken = login(user.getUsername(), userPassword);
		String adminToken = login(admin.getUsername(), adminPassword);
		Task ownTask = taskRepository.saveAndFlush(new Task("status-own-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, user, user, null));
		Task assignedTask = taskRepository.saveAndFlush(new Task("status-assigned-" + suffix, null,
				TaskStatus.IN_PROGRESS, TaskPriority.LOW, other, user, null));
		Task unrelatedTask = taskRepository.saveAndFlush(new Task("status-unrelated-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, other, other, null));
		Task unassignedTask = taskRepository.saveAndFlush(new Task("status-unassigned-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, user, null, null));
		Task assignedToOther = taskRepository.saveAndFlush(new Task("status-assigned-other-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, user, other, null));
		String inProgress = "{\"status\":\"IN_PROGRESS\"}";
		String completed = "{\"status\":\"COMPLETED\"}";

		mockMvc.perform(patch("/api/v1/tasks/{id}/status", unrelatedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", unassignedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TASK_ASSIGNEE_REQUIRED"));
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", assignedToOther.getId())
				.header("Authorization", "Bearer " + userToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isForbidden());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", unrelatedTask.getId())
				.header("Authorization", "Bearer " + userToken).header("If-Match", "\"1\"")
				.contentType(MediaType.APPLICATION_JSON).content(completed))
				.andExpect(status().isNotFound());

		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + userToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
				.andExpect(jsonPath("$.version").value(1));
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + userToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(completed))
				.andExpect(status().isConflict());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + userToken).header("If-Match", "\"1\"")
				.contentType(MediaType.APPLICATION_JSON).content(completed))
				.andExpect(status().isOk()).andExpect(header().string("ETag", "\"2\""))
				.andExpect(jsonPath("$.status").value("COMPLETED"));
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"2\"")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TASK_COMPLETED_READ_ONLY"));

		mockMvc.perform(patch("/api/v1/tasks/{id}/status", assignedTask.getId())
				.header("Authorization", "Bearer " + userToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(completed))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
		Task legacyUnassigned = taskRepository.saveAndFlush(new Task("legacy-unassigned-" + suffix, null,
				TaskStatus.IN_PROGRESS, TaskPriority.MEDIUM, user, null, null));
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", legacyUnassigned.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(completed))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.assignedTo").doesNotExist());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", UUID.randomUUID())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isNotFound());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isPreconditionRequired());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "invalid")
				.contentType(MediaType.APPLICATION_JSON).content(inProgress))
				.andExpect(status().isBadRequest());
		mockMvc.perform(patch("/api/v1/tasks/{id}/status", ownTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"2\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BLOCKED\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void taskDeletionEnforcesAuthorizationVersionPreconditionsAndPreservesUsers() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String alicePassword = "phase3d-alice-" + suffix;
		String bobPassword = "phase3d-bob-" + suffix;
		String adminPassword = "phase3d-admin-" + suffix;
		User alice = userRepository.saveAndFlush(new User("phase3d-alice-" + suffix,
				passwordEncoder.encode(alicePassword), UserRole.USER));
		User bob = userRepository.saveAndFlush(new User("phase3d-bob-" + suffix,
				passwordEncoder.encode(bobPassword), UserRole.USER));
		User admin = userRepository.saveAndFlush(new User("phase3d-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String aliceToken = login(alice.getUsername(), alicePassword);
		String adminToken = login(admin.getUsername(), adminPassword);
		Task ownTask = taskRepository.saveAndFlush(new Task("delete-own-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, alice, null, null));
		Task assignedTask = taskRepository.saveAndFlush(new Task("delete-assigned-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, bob, alice, null));
		Task unrelatedTask = taskRepository.saveAndFlush(new Task("delete-unrelated-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, bob, alice, null));

		mockMvc.perform(delete("/api/v1/tasks/{id}", unrelatedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\""))
				.andExpect(status().isNoContent()).andExpect(content().string(""));
		assertThat(taskRepository.existsById(unrelatedTask.getId())).isFalse();
		assertThat(userRepository.existsById(bob.getId())).isTrue();
		assertThat(userRepository.existsById(alice.getId())).isTrue();

		mockMvc.perform(delete("/api/v1/tasks/{id}", ownTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\""))
				.andExpect(status().isNoContent()).andExpect(content().string(""));
		mockMvc.perform(delete("/api/v1/tasks/{id}", assignedTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\""))
				.andExpect(status().isForbidden());
        assertThat(taskRepository.existsById(assignedTask.getId())).isTrue();

		Task protectedTask = taskRepository.saveAndFlush(new Task("delete-protected-" + suffix, null,
				TaskStatus.PENDING, TaskPriority.LOW, bob, null, null));
		mockMvc.perform(delete("/api/v1/tasks/{id}", protectedTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\""))
				.andExpect(status().isNotFound());
		assertThat(taskRepository.existsById(protectedTask.getId())).isTrue();
		mockMvc.perform(delete("/api/v1/tasks/{id}", UUID.randomUUID())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\""))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/v1/tasks/{id}", protectedTask.getId())
				.header("Authorization", "Bearer " + adminToken))
				.andExpect(status().isPreconditionRequired());
		mockMvc.perform(delete("/api/v1/tasks/{id}", protectedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "invalid"))
				.andExpect(status().isBadRequest());

		mockMvc.perform(put("/api/v1/tasks/{id}", protectedTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Updated before delete\",\"description\":null,\"priority\":\"LOW\"}"))
				.andExpect(status().isNotFound());
		mockMvc.perform(put("/api/v1/tasks/{id}", protectedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Updated before delete\",\"description\":null,\"priority\":\"LOW\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(delete("/api/v1/tasks/{id}", protectedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\""))
				.andExpect(status().isConflict());
		assertThat(taskRepository.existsById(protectedTask.getId())).isTrue();

		Task inProgressTask = taskRepository.saveAndFlush(new Task("delete-in-progress-" + suffix, null,
				TaskStatus.IN_PROGRESS, TaskPriority.LOW, alice, alice, null));
		mockMvc.perform(delete("/api/v1/tasks/{id}", inProgressTask.getId())
				.header("Authorization", "Bearer " + aliceToken).header("If-Match", "\"0\""))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/v1/tasks/{id}", inProgressTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\""))
				.andExpect(status().isNoContent());

		Task completedTask = taskRepository.saveAndFlush(new Task("delete-completed-" + suffix, null,
				TaskStatus.COMPLETED, TaskPriority.LOW, alice, alice, null));
		mockMvc.perform(delete("/api/v1/tasks/{id}", completedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\""))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TASK_COMPLETED_READ_ONLY"));
		mockMvc.perform(put("/api/v1/tasks/{id}", completedTask.getId())
				.header("Authorization", "Bearer " + adminToken).header("If-Match", "\"0\"")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Changed completed\",\"description\":null,\"priority\":\"LOW\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TASK_COMPLETED_READ_ONLY"));
		assertThat(taskRepository.existsById(completedTask.getId())).isTrue();
	}

	@Test
	void concurrentTaskMutationsRemainSerializedAndVersionChecked() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String alicePassword = "concurrency-alice-" + suffix;
		String bobPassword = "concurrency-bob-" + suffix;
		String adminPassword = "concurrency-admin-" + suffix;
		User alice = userRepository.saveAndFlush(new User("concurrency-alice-" + suffix,
				passwordEncoder.encode(alicePassword), UserRole.USER));
		User bob = userRepository.saveAndFlush(new User("concurrency-bob-" + suffix,
				passwordEncoder.encode(bobPassword), UserRole.USER));
		User admin = userRepository.saveAndFlush(new User("concurrency-admin-" + suffix,
				passwordEncoder.encode(adminPassword), UserRole.ADMIN));
		String aliceToken = login(alice.getUsername(), alicePassword);
		String adminToken = login(admin.getUsername(), adminPassword);

		Task assignVsStart = saveTask("race-assign-start-" + suffix, TaskStatus.PENDING, alice, alice);
		int[] assignStart = race(
				() -> assign(aliceToken, assignVsStart, 0, bob.getId()),
				() -> setStatus(adminToken, assignVsStart, 0, "IN_PROGRESS"));
		assertThat(assignStart).containsExactlyInAnyOrder(409, 409);
		Task afterAssignStart = taskRepository.findById(assignVsStart.getId()).orElseThrow();
		assertThat((afterAssignStart.getStatus() == TaskStatus.IN_PROGRESS
				&& afterAssignStart.getAssignedTo().getId().equals(alice.getId()))
				|| (afterAssignStart.getStatus() == TaskStatus.PENDING
						&& afterAssignStart.getAssignedTo().getId().equals(bob.getId()))).isTrue();

		Task unassignVsStart = saveTask("race-unassign-start-" + suffix, TaskStatus.PENDING, alice, alice);
		int[] unassignStart = race(
				() -> assign(aliceToken, unassignVsStart, 0, null),
				() -> setStatus(aliceToken, unassignVsStart, 0, "IN_PROGRESS"));
		assertThat(unassignStart).contains(200, 409);
		Task afterUnassignStart = taskRepository.findById(unassignVsStart.getId()).orElseThrow();
		assertThat(afterUnassignStart.getStatus() == TaskStatus.IN_PROGRESS
				|| (afterUnassignStart.getStatus() == TaskStatus.PENDING && afterUnassignStart.getAssignedTo() == null))
				.isTrue();

		Task amendVsComplete = saveTask("race-amend-complete-" + suffix, TaskStatus.IN_PROGRESS, alice, alice);
		int[] amendComplete = race(
				() -> updateTitle(aliceToken, amendVsComplete, 0, "Amended under race"),
				() -> setStatus(aliceToken, amendVsComplete, 0, "COMPLETED"));
		assertThat(amendComplete).contains(200, 409);
		Task afterAmendComplete = taskRepository.findById(amendVsComplete.getId()).orElseThrow();
		assertThat(afterAmendComplete.getStatus() == TaskStatus.COMPLETED
				|| (afterAmendComplete.getStatus() == TaskStatus.IN_PROGRESS
						&& afterAmendComplete.getTitle().equals("Amended under race"))).isTrue();

		Task deleteVsComplete = saveTask("race-delete-complete-" + suffix, TaskStatus.IN_PROGRESS, alice, alice);
		int[] deleteComplete = race(
				() -> deleteTaskRequest(adminToken, deleteVsComplete, 0),
				() -> setStatus(aliceToken, deleteVsComplete, 0, "COMPLETED"));
		assertThat(deleteComplete).satisfiesAnyOf(
				codes -> assertThat(codes).containsExactlyInAnyOrder(204, 404),
				codes -> assertThat(codes).containsExactlyInAnyOrder(200, 409));
		if (taskRepository.existsById(deleteVsComplete.getId())) {
			assertThat(taskRepository.findById(deleteVsComplete.getId()).orElseThrow().getStatus())
					.isEqualTo(TaskStatus.COMPLETED);
		}

		Task reassignVsStart = saveTask("race-reassign-start-" + suffix, TaskStatus.PENDING, alice, alice);
		int[] reassignStart = race(
				() -> assign(aliceToken, reassignVsStart, 0, bob.getId()),
				() -> setStatus(aliceToken, reassignVsStart, 0, "IN_PROGRESS"));
		assertThat(reassignStart).contains(200, 409);

		Task duplicateStart = saveTask("race-duplicate-start-" + suffix, TaskStatus.PENDING, alice, alice);
		int[] duplicateStatus = race(
				() -> setStatus(aliceToken, duplicateStart, 0, "IN_PROGRESS"),
				() -> setStatus(aliceToken, duplicateStart, 0, "IN_PROGRESS"));
		assertThat(duplicateStatus).contains(200, 409);
		assertThat(taskRepository.findById(duplicateStart.getId()).orElseThrow().getVersion()).isEqualTo(1L);
	}

	@Test
	void concurrentPasswordChangesUsingOneCredentialAllowOnlyOneUpdate() throws Exception {
		String suffix = UUID.randomUUID().toString();
		String currentPassword = "temporary-password-" + suffix;
		String newPassword = "permanent-password-" + suffix;
		User user = userRepository.saveAndFlush(new User("password-race-" + suffix,
				passwordEncoder.encode(currentPassword), UserRole.USER, true));
		String token = login(user.getUsername(), currentPassword);

		int[] results = race(
				() -> changePassword(token, currentPassword, newPassword),
				() -> changePassword(token, currentPassword, newPassword));
		assertThat(java.util.Arrays.stream(results).filter(status -> status == 204).count()).isEqualTo(1L);
		assertThat(java.util.Arrays.stream(results).allMatch(status -> status == 204 || status == 400 || status == 401)).isTrue();
		User updated = userRepository.findById(user.getId()).orElseThrow();
		assertThat(updated.getCredentialVersion()).isEqualTo(1L);
		assertThat(updated.isPasswordChangeRequired()).isFalse();
		assertThat(passwordEncoder.matches(newPassword, updated.getPasswordHash())).isTrue();
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
				.andExpect(status().isUnauthorized());
		String newToken = login(user.getUsername(), newPassword);
		mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + newToken))
				.andExpect(status().isOk());
	}

	private Task saveTask(String title, TaskStatus status, User creator, User assignee) {
		return taskRepository.saveAndFlush(new Task(title, null, status, TaskPriority.MEDIUM, creator, assignee, null));
	}

	private int assign(String token, Task task, long version, UUID assigneeId) throws Exception {
		String body = "{\"assigneeId\":" + (assigneeId == null ? "null" : "\"" + assigneeId + "\"") + "}";
		return mockMvc.perform(patch("/api/v1/tasks/{id}/assignee", task.getId())
				.header("Authorization", "Bearer " + token).header("If-Match", "\"" + version + "\"")
				.contentType(MediaType.APPLICATION_JSON).content(body))
				.andReturn().getResponse().getStatus();
	}

	private int setStatus(String token, Task task, long version, String status) throws Exception {
		return mockMvc.perform(patch("/api/v1/tasks/{id}/status", task.getId())
				.header("Authorization", "Bearer " + token).header("If-Match", "\"" + version + "\"")
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"))
				.andReturn().getResponse().getStatus();
	}

	private int updateTitle(String token, Task task, long version, String title) throws Exception {
		return mockMvc.perform(put("/api/v1/tasks/{id}", task.getId())
				.header("Authorization", "Bearer " + token).header("If-Match", "\"" + version + "\"")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"" + title + "\",\"description\":null,\"priority\":\"MEDIUM\"}"))
				.andReturn().getResponse().getStatus();
	}

	private int changePassword(String token, String currentPassword, String newPassword) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/change-password")
				.header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"" + currentPassword + "\",\"newPassword\":\"" + newPassword + "\"}"))
				.andReturn().getResponse().getStatus();
	}

	private int deleteTaskRequest(String token, Task task, long version) throws Exception {
		return mockMvc.perform(delete("/api/v1/tasks/{id}", task.getId())
				.header("Authorization", "Bearer " + token).header("If-Match", "\"" + version + "\""))
				.andReturn().getResponse().getStatus();
	}

	private int[] race(Callable<Integer> firstOperation, Callable<Integer> secondOperation) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			Future<Integer> first = executor.submit(() -> awaitAndRun(ready, start, firstOperation));
			Future<Integer> second = executor.submit(() -> awaitAndRun(ready, start, secondOperation));
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			return new int[] { first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS) };
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	private int awaitAndRun(CountDownLatch ready, CountDownLatch start, Callable<Integer> operation) throws Exception {
		ready.countDown();
		if (!start.await(5, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Concurrent test start timed out");
		}
		return operation.call();
	}

	private String login(String username, String password) throws Exception {
		String content = "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
		String response = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(content))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresIn").value(900))
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.accessToken");
	}
}
