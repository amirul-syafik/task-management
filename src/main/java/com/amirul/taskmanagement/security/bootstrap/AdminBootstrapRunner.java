package com.amirul.taskmanagement.security.bootstrap;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;
import com.amirul.taskmanagement.user.UsernameNormalizer;
import com.amirul.taskmanagement.user.PasswordPolicy;

@Component
public class AdminBootstrapRunner implements ApplicationRunner {

	private static final String USERNAME_PROPERTY = "BOOTSTRAP_ADMIN_USERNAME";
	private static final String PASSWORD_PROPERTY = "BOOTSTRAP_ADMIN_PASSWORD";

	private final Environment environment;
	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;

	public AdminBootstrapRunner(Environment environment, UserRepository userRepository, PasswordEncoder passwordEncoder) {
		this.environment = environment;
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
	}

	@Override
	public void run(ApplicationArguments args) {
		boolean usernameConfigured = environment.containsProperty(USERNAME_PROPERTY);
		boolean passwordConfigured = environment.containsProperty(PASSWORD_PROPERTY);
		if (usernameConfigured != passwordConfigured) {
			throw new IllegalStateException("Both BOOTSTRAP_ADMIN_USERNAME and BOOTSTRAP_ADMIN_PASSWORD must be supplied together");
		}
		if (!usernameConfigured) {
			return;
		}

		String username = UsernameNormalizer.normalize(environment.getProperty(USERNAME_PROPERTY));
		String password = environment.getProperty(PASSWORD_PROPERTY);
		if (username.isEmpty() || username.codePointCount(0, username.length()) > 100
				|| password == null || password.isBlank()) {
			throw new IllegalStateException("Bootstrap admin username and password must be non-empty; username must not exceed 100 characters");
		}

		if (userRepository.existsByRole(UserRole.ADMIN)) {
			return;
		}
		if (!PasswordPolicy.isValidPassword(password)) {
			throw new IllegalStateException(
					"Bootstrap admin password must be 12 to 72 characters and no more than 72 UTF-8 bytes");
		}
		var existing = userRepository.findByCanonicalUsername(username);
		if (existing.isPresent()) {
			throw new IllegalStateException("Bootstrap username already belongs to a non-admin account");
		}
		userRepository.save(new User(username, passwordEncoder.encode(password), UserRole.ADMIN, true));
	}
}
