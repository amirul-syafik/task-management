package com.amirul.taskmanagement.user;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.amirul.taskmanagement.user.dto.UserCreateRequest;
import com.amirul.taskmanagement.user.dto.AssignableUserResponse;
import com.amirul.taskmanagement.user.dto.UserResponse;

@Service
public class UserManagementService {
	private static final int MAX_PAGE_SIZE = 100;
	private static final long MAX_PAGE_OFFSET = 100_000L;

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;

	public UserManagementService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional(readOnly = true)
	public Page<UserResponse> listUsers(UUID authenticatedUserId, int page, int size) {
		requireAdmin(authenticatedUserId);
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > MAX_PAGE_OFFSET) {
			throw new InvalidUserQueryException();
		}
		return userRepository.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "username")))
				.map(UserResponse::from);
	}

	@Transactional(readOnly = true)
	public Page<AssignableUserResponse> listAssignableUsers(UUID authenticatedUserId, int page, int size) {
		validatePage(page, size);
		return userRepository.findAssignableUsers(authenticatedUserId,
				PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "username")));
	}

	@Transactional
	public UserResponse createUser(UUID authenticatedUserId, UserCreateRequest request) {
		requireAdmin(authenticatedUserId);
		String username = UsernameNormalizer.normalize(request.username());
		if (username.isBlank() || username.length() > 100) {
			throw new InvalidUserQueryException();
		}
		if (userRepository.existsByUsername(username)) {
			throw new DuplicateUsernameException();
		}
		UserRole role = request.role() == null ? UserRole.USER : request.role();
		User user = new User(username, passwordEncoder.encode(request.password()), role, true);
		try {
			return UserResponse.from(userRepository.saveAndFlush(user));
		} catch (org.springframework.dao.DataIntegrityViolationException exception) {
			if (isUsernameConstraintViolation(exception)) {
				throw new DuplicateUsernameException();
			}
			throw exception;
		}
	}

	private boolean isUsernameConstraintViolation(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
				return "uk_users_username".equals(violation.getConstraintName());
			}
		}
		return false;
	}

	private void requireAdmin(UUID authenticatedUserId) {
		User actor = userRepository.findById(authenticatedUserId)
				.orElseThrow(() -> new AuthenticationServiceException("Authenticated account is unavailable"));
		if (actor.getRole() != UserRole.ADMIN) {
			throw new UserManagementForbiddenException();
		}
	}

	private void validatePage(int page, int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > MAX_PAGE_OFFSET) {
			throw new InvalidUserQueryException();
		}
	}
}
