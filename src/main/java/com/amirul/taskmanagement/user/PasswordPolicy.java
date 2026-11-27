package com.amirul.taskmanagement.user;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
	public static final int MIN_CHARACTERS = 12;
	public static final int MAX_CHARACTERS = 72;
	public static final int MAX_UTF8_BYTES = 72;

	private PasswordPolicy() {
	}

	public static boolean isWithinBcryptLimit(String password) {
		return password == null || password.getBytes(StandardCharsets.UTF_8).length <= MAX_UTF8_BYTES;
	}

	public static boolean isValidPassword(String password) {
		return password != null && !password.isBlank()
				&& password.length() >= MIN_CHARACTERS && password.length() <= MAX_CHARACTERS
				&& isWithinBcryptLimit(password);
	}
}
