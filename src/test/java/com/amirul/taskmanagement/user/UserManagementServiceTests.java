package com.amirul.taskmanagement.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.amirul.taskmanagement.user.dto.UserCreateRequest;
import com.amirul.taskmanagement.user.dto.AssignableUserResponse;
import com.amirul.taskmanagement.user.UserRole;

class UserManagementServiceTests {
	private UserRepository repository;
	private PasswordEncoder passwordEncoder;
	private UserManagementService service;
	private final UUID adminId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		repository = mock(UserRepository.class);
		passwordEncoder = mock(PasswordEncoder.class);
		service = new UserManagementService(repository, passwordEncoder);
	}

	@Test
	void adminCanListOnlySafeUserResponses() {
		User admin = new User("admin", "admin-hash", UserRole.ADMIN);
		User user = new User("person", "user-hash", UserRole.USER);
		when(repository.findById(adminId)).thenReturn(Optional.of(admin));
		when(repository.findAll(any(PageRequest.class))).thenReturn(new PageImpl<>(java.util.List.of(user)));

		var page = service.listUsers(adminId, 0, 100);

		assertThat(page.getContent()).singleElement().satisfies(response -> {
			assertThat(response.username()).isEqualTo("person");
			assertThat(response.role()).isEqualTo(UserRole.USER);
			assertThat(java.util.Arrays.stream(response.getClass().getRecordComponents())
					.map(java.lang.reflect.RecordComponent::getName).toList())
				.doesNotContain("passwordHash", "createdAt", "updatedAt");
		});
	}

	@Test
	void assignableUserListReturnsOnlyAssignmentFieldsWithoutAdminRoleRequirement() {
		var assignable = new AssignableUserResponse(UUID.randomUUID(), "person");
		when(repository.findAssignableUsers(org.mockito.ArgumentMatchers.eq(adminId), any(PageRequest.class)))
				.thenReturn(new PageImpl<>(java.util.List.of(assignable)));

		var page = service.listAssignableUsers(adminId, 0, 100);

		assertThat(page.getContent()).containsExactly(assignable);
		assertThat(java.util.Arrays.stream(AssignableUserResponse.class.getRecordComponents())
				.map(java.lang.reflect.RecordComponent::getName).toList())
				.containsExactly("id", "username");
		verify(repository).findAssignableUsers(org.mockito.ArgumentMatchers.eq(adminId), any(PageRequest.class));
	}

	@Test
	void assignableUserListPassesCurrentUserExclusionToRepositoryBeforePagination() {
		UUID currentUserId = UUID.randomUUID();
		when(repository.findAssignableUsers(org.mockito.ArgumentMatchers.eq(currentUserId), any(PageRequest.class)))
				.thenReturn(new PageImpl<>(java.util.List.of()));

		service.listAssignableUsers(currentUserId, 1, 20);

		verify(repository).findAssignableUsers(org.mockito.ArgumentMatchers.eq(currentUserId), any(PageRequest.class));
	}

	@Test
	void assignableUserPaginationIsValidated() {
		assertThatThrownBy(() -> service.listAssignableUsers(adminId, 0, 101))
				.isInstanceOf(InvalidUserQueryException.class);
	}

	@Test
	void userCannotListOrCreateAccounts() {
		when(repository.findById(adminId)).thenReturn(Optional.of(new User("member", "hash", UserRole.USER)));

		assertThatThrownBy(() -> service.listUsers(adminId, 0, 100))
				.isInstanceOf(UserManagementForbiddenException.class);
		assertThatThrownBy(() -> service.createUser(adminId,
				new UserCreateRequest("another", "a-long-enough-password")))
				.isInstanceOf(UserManagementForbiddenException.class);
	}

	@Test
	void adminCreationNormalizesUsernameHashesPasswordAndForcesUserRole() {
		String rawPassword = "correct-horse-battery-staple";
		when(repository.findById(adminId)).thenReturn(Optional.of(new User("admin", "hash", UserRole.ADMIN)));
		when(repository.existsByUsername("normalized-name")).thenReturn(false);
		when(passwordEncoder.encode(rawPassword)).thenReturn("bcrypt-hash");
		when(repository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User saved = invocation.getArgument(0);
			org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
			return saved;
		});

		var response = service.createUser(adminId, new UserCreateRequest(" Normalized-Name ", rawPassword));

		var captor = org.mockito.ArgumentCaptor.forClass(User.class);
		verify(repository).saveAndFlush(captor.capture());
		assertThat(captor.getValue().getUsername()).isEqualTo("normalized-name");
		assertThat(captor.getValue().getPasswordHash()).isEqualTo("bcrypt-hash");
		assertThat(captor.getValue().getRole()).isEqualTo(UserRole.USER);
		assertThat(captor.getValue().isPasswordChangeRequired()).isTrue();
		assertThat(response.username()).isEqualTo("normalized-name");
		assertThat(response.role()).isEqualTo(UserRole.USER);
		assertThat(java.util.Arrays.stream(response.getClass().getRecordComponents())
				.map(java.lang.reflect.RecordComponent::getName).toList()).doesNotContain("passwordHash");
		verify(passwordEncoder).encode(rawPassword);
	}

	@Test
	void canonicalDuplicateUsernameReturnsConflictException() {
		when(repository.findById(adminId)).thenReturn(Optional.of(new User("admin", "hash", UserRole.ADMIN)));
		when(repository.existsByUsername("same-name")).thenReturn(true);

		assertThatThrownBy(() -> service.createUser(adminId,
				new UserCreateRequest(" Same-Name ", "correct-horse-battery-staple")))
				.isInstanceOf(DuplicateUsernameException.class);
	}

	@Test
	void adminCanCreateAdminWhenExplicitlyRequested() {
		when(repository.findById(adminId)).thenReturn(Optional.of(new User("admin", "hash", UserRole.ADMIN)));
		when(repository.existsByUsername("second-admin")).thenReturn(false);
		when(passwordEncoder.encode("a-long-enough-password")).thenReturn("bcrypt-hash");
		when(repository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		var response = service.createUser(adminId,
				new UserCreateRequest("second-admin", "a-long-enough-password", UserRole.ADMIN));

		assertThat(response.role()).isEqualTo(UserRole.ADMIN);
		org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
		verify(repository).saveAndFlush(captor.capture());
		assertThat(captor.getValue().isPasswordChangeRequired()).isTrue();
	}

	@Test
	void userCannotCreateAdminByManipulatingRequestedRole() {
		when(repository.findById(adminId)).thenReturn(Optional.of(new User("member", "hash", UserRole.USER)));

		assertThatThrownBy(() -> service.createUser(adminId,
				new UserCreateRequest("escalated", "a-long-enough-password", UserRole.ADMIN)))
				.isInstanceOf(UserManagementForbiddenException.class);
		org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).saveAndFlush(any(User.class));
	}

	@Test
	void invalidPaginationIsRejected() {
		when(repository.findById(adminId)).thenReturn(Optional.of(new User("admin", "hash", UserRole.ADMIN)));
		assertThatThrownBy(() -> service.listUsers(adminId, -1, 100))
				.isInstanceOf(InvalidUserQueryException.class);
	}
}
