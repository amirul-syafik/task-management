package com.amirul.taskmanagement.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.amirul.taskmanagement.auth.dto.ChangePasswordRequest;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

class PasswordChangeServiceTests {
	private final UserRepository userRepository = mock(UserRepository.class);
	private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
	private final PasswordChangeService service = new PasswordChangeService(userRepository, passwordEncoder);

	@Test
	void bothAdminsAndUsersCanChangeTheirOwnPasswordsAndClearTheRequirement() {
		for (UserRole role : UserRole.values()) {
			UUID userId = UUID.randomUUID();
			String originalPassword = "temporary-password-123";
			User user = new User("person-" + role.name().toLowerCase(), passwordEncoder.encode(originalPassword), role, true);
			when(userRepository.findByIdForPasswordChange(userId)).thenReturn(Optional.of(user));
			when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

			service.changeOwnPassword(userId, new ChangePasswordRequest(originalPassword, "permanent-password-456"));

			assertThat(user.getPasswordHash()).isNotEqualTo(originalPassword);
			assertThat(user.getPasswordHash()).startsWith("$2");
			assertThat(passwordEncoder.matches(originalPassword, user.getPasswordHash())).isFalse();
			assertThat(passwordEncoder.matches("permanent-password-456", user.getPasswordHash())).isTrue();
			assertThat(user.isPasswordChangeRequired()).isFalse();
			assertThat(user.getCredentialVersion()).isEqualTo(1L);
		}
	}

	@Test
	void incorrectCurrentPasswordDoesNotUpdateHashOrClearRequiredState() {
		UUID userId = UUID.randomUUID();
		String hash = passwordEncoder.encode("temporary-password-123");
		User user = new User("member", hash, UserRole.USER, true);
		when(userRepository.findByIdForPasswordChange(userId)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.changeOwnPassword(userId,
				new ChangePasswordRequest("incorrect-password", "permanent-password-456")))
				.isInstanceOf(InvalidCurrentPasswordException.class);
		assertThat(user.getPasswordHash()).isEqualTo(hash);
		assertThat(user.isPasswordChangeRequired()).isTrue();
		assertThat(user.getCredentialVersion()).isZero();
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void rejectsUnchangedPasswordWithoutUpdatingAccount() {
		UUID userId = UUID.randomUUID();
		String hash = passwordEncoder.encode("current-password-123");
		User user = new User("member", hash, UserRole.USER, false);
		when(userRepository.findByIdForPasswordChange(userId)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> service.changeOwnPassword(userId,
				new ChangePasswordRequest("current-password-123", "current-password-123")))
				.isInstanceOf(UnchangedPasswordException.class);
		assertThat(user.getPasswordHash()).isEqualTo(hash);
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void passwordHashingFailureLeavesAllAccountCredentialStateUnchanged() {
		UUID userId = UUID.randomUUID();
		String currentHash = passwordEncoder.encode("current-password-123");
		User user = new User("member", currentHash, UserRole.USER, true);
		when(userRepository.findByIdForPasswordChange(userId)).thenReturn(Optional.of(user));
		PasswordEncoder failingEncoder = mock(PasswordEncoder.class);
		when(failingEncoder.matches("current-password-123", currentHash)).thenReturn(true);
		when(failingEncoder.matches("new-password-456", currentHash)).thenReturn(false);
		when(failingEncoder.encode("new-password-456")).thenThrow(new IllegalStateException("encoder unavailable"));
		PasswordChangeService failingService = new PasswordChangeService(userRepository, failingEncoder);

		assertThatThrownBy(() -> failingService.changeOwnPassword(userId,
				new ChangePasswordRequest("current-password-123", "new-password-456")))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("encoder unavailable");
		assertThat(user.getPasswordHash()).isEqualTo(currentHash);
		assertThat(user.isPasswordChangeRequired()).isTrue();
		assertThat(user.getCredentialVersion()).isZero();
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}
}
