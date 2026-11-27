package com.amirul.taskmanagement.user.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.amirul.taskmanagement.user.UserRole;
import com.amirul.taskmanagement.user.PasswordPolicy;

public record UserCreateRequest(
		@NotBlank @Size(max = 100) String username,
		@NotBlank @Size(min = PasswordPolicy.MIN_CHARACTERS, max = PasswordPolicy.MAX_CHARACTERS) String password,
		UserRole role) {

	public UserCreateRequest(String username, String password) {
		this(username, password, UserRole.USER);
	}

	@AssertTrue(message = "must not exceed 72 UTF-8 bytes")
	public boolean isPasswordWithinBcryptLimit() {
		return PasswordPolicy.isWithinBcryptLimit(password);
	}
}
