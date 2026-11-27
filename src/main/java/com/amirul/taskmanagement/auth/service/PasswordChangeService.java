package com.amirul.taskmanagement.auth.service;

import java.util.UUID;

import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.amirul.taskmanagement.auth.dto.ChangePasswordRequest;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;

@Service
public class PasswordChangeService {
	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;

	public PasswordChangeService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public void changeOwnPassword(UUID authenticatedUserId, ChangePasswordRequest request) {
		User user = userRepository.findByIdForPasswordChange(authenticatedUserId)
				.orElseThrow(() -> new AuthenticationServiceException("Authenticated account is unavailable"));
		if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
			throw new InvalidCurrentPasswordException();
		}
		if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
			throw new UnchangedPasswordException();
		}

		user.changePassword(passwordEncoder.encode(request.newPassword()));
		try {
			userRepository.saveAndFlush(user);
		} catch (org.springframework.dao.OptimisticLockingFailureException exception) {
			throw new PasswordChangeConflictException();
		}
	}
}
