package com.amirul.taskmanagement.security.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

class AdminBootstrapRunnerTests {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
	private MockEnvironment environment;

	@BeforeEach
	void setUp() {
		environment = new MockEnvironment();
	}

	@Test
	void createsOneCanonicalAdminWithBcryptPasswordWhenNoAdminExists() {
		environment.withProperty("BOOTSTRAP_ADMIN_USERNAME", "  AdMin  ")
				.withProperty("BOOTSTRAP_ADMIN_PASSWORD", "correct-horse-battery-staple");
		when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
		when(userRepository.findByCanonicalUsername("admin")).thenReturn(Optional.empty());
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		new AdminBootstrapRunner(environment, userRepository, passwordEncoder).run(null);

		var captor = org.mockito.ArgumentCaptor.forClass(User.class);
		verify(userRepository).save(captor.capture());
		User saved = captor.getValue();
		assertThat(saved.getUsername()).isEqualTo("admin");
		assertThat(saved.getRole()).isEqualTo(UserRole.ADMIN);
		assertThat(saved.isPasswordChangeRequired()).isTrue();
		assertThat(saved.getPasswordHash()).startsWith("$2");
		assertThat(passwordEncoder.matches("correct-horse-battery-staple", saved.getPasswordHash())).isTrue();
	}

	@Test
	void leavesAnExistingAdminAndPasswordUntouched() {
		environment.withProperty("BOOTSTRAP_ADMIN_USERNAME", "replacement-name")
				.withProperty("BOOTSTRAP_ADMIN_PASSWORD", "replacement-password");
		when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(true);

		new AdminBootstrapRunner(environment, userRepository, passwordEncoder).run(null);

		verify(userRepository, never()).save(any(User.class));
		verify(userRepository, never()).findByCanonicalUsername(any());
	}

	@Test
	void partialOrInvalidBootstrapConfigurationFailsClearly() {
		environment.withProperty("BOOTSTRAP_ADMIN_USERNAME", "admin");
		assertThatThrownBy(() -> new AdminBootstrapRunner(environment, userRepository, passwordEncoder).run(null))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("must be supplied together");
		MockEnvironment passwordOnly = new MockEnvironment().withProperty("BOOTSTRAP_ADMIN_PASSWORD", "valid-bootstrap-password");
		assertThatThrownBy(() -> new AdminBootstrapRunner(passwordOnly, userRepository, passwordEncoder).run(null))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("must be supplied together");

		MockEnvironment blank = new MockEnvironment()
				.withProperty("BOOTSTRAP_ADMIN_USERNAME", " ")
				.withProperty("BOOTSTRAP_ADMIN_PASSWORD", "valid-bootstrap-password");
		assertThatThrownBy(() -> new AdminBootstrapRunner(blank, userRepository, passwordEncoder).run(null))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("must be non-empty");
	}

	@Test
	void rejectsBootstrapPasswordsOutsideTheAccountPasswordPolicy() {
		for (String password : new String[] { "short-pass", "x".repeat(73), "é".repeat(37) }) {
			MockEnvironment configured = new MockEnvironment()
					.withProperty("BOOTSTRAP_ADMIN_USERNAME", "bootstrap-admin")
					.withProperty("BOOTSTRAP_ADMIN_PASSWORD", password);
			when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
			assertThatThrownBy(() -> new AdminBootstrapRunner(configured, userRepository, passwordEncoder).run(null))
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("12 to 72 characters");
		}
		verify(userRepository, never()).save(any(User.class));
	}

	@Test
	void doesNotCreateASecondAdminAndRejectsBootstrapNameOwnedByAUser() {
		environment.withProperty("BOOTSTRAP_ADMIN_USERNAME", "existing-user")
				.withProperty("BOOTSTRAP_ADMIN_PASSWORD", "valid-bootstrap-password");
		when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
		when(userRepository.findByCanonicalUsername("existing-user"))
				.thenReturn(Optional.of(new User("existing-user", "hash", UserRole.USER)));

		assertThatThrownBy(() -> new AdminBootstrapRunner(environment, userRepository, passwordEncoder).run(null))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("non-admin account");
		verify(userRepository, never()).save(any(User.class));
	}

	@Test
	void isDisabledWhenNeitherBootstrapVariableIsPresent() {
		new AdminBootstrapRunner(environment, userRepository, passwordEncoder).run(null);

		verify(userRepository, never()).existsByRole(any());
		verify(userRepository, never()).save(any(User.class));
	}
}
