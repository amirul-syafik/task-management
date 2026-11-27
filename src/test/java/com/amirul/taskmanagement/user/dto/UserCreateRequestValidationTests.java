package com.amirul.taskmanagement.user.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

class UserCreateRequestValidationTests {
	private Validator validator;

	@BeforeEach
	void setUp() {
		validator = Validation.buildDefaultValidatorFactory().getValidator();
	}

	@Test
	void acceptsPasswordWithinBcryptUtf8ByteLimit() {
		assertThat(validator.validate(new UserCreateRequest("employee", "x".repeat(72)))).isEmpty();
	}

	@Test
	void rejectsPasswordOverBcryptUtf8ByteLimitEvenWhenCharacterCountIsValid() {
		Set<?> violations = validator.validate(new UserCreateRequest("employee", "é".repeat(37)));
		assertThat(violations).isNotEmpty();
	}
}
