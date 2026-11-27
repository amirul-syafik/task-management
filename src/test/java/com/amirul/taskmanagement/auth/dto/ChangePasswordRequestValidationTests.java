package com.amirul.taskmanagement.auth.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

class ChangePasswordRequestValidationTests {
	private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

	@Test
	void enforcesPasswordPresenceLengthAndUtf8BcryptLimit() {
		assertThat(validator.validate(new ChangePasswordRequest("", "short"))).isNotEmpty();
		assertThat(validator.validate(new ChangePasswordRequest("current-password", "x".repeat(73)))).isNotEmpty();
		assertThat(validator.validate(new ChangePasswordRequest("current-password", "é".repeat(37)))).isNotEmpty();
		assertThat(validator.validate(new ChangePasswordRequest("current-password", "é".repeat(36)))).isEmpty();
	}

	@Test
	void acceptsOnlyCurrentAndNewPasswordFields() {
		Set<String> fields = java.util.Arrays.stream(ChangePasswordRequest.class.getRecordComponents())
				.map(java.lang.reflect.RecordComponent::getName).collect(java.util.stream.Collectors.toSet());
		assertThat(fields).containsExactlyInAnyOrder("currentPassword", "newPassword");
	}
}
