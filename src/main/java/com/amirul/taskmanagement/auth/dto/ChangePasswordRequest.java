package com.amirul.taskmanagement.auth.dto;

import com.amirul.taskmanagement.user.PasswordPolicy;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
		@NotBlank String currentPassword,
		@NotBlank @Size(min = PasswordPolicy.MIN_CHARACTERS, max = PasswordPolicy.MAX_CHARACTERS) String newPassword) {

	@AssertTrue(message = "must not exceed 72 UTF-8 bytes")
	public boolean isNewPasswordWithinBcryptLimit() {
		return PasswordPolicy.isWithinBcryptLimit(newPassword);
	}
}
