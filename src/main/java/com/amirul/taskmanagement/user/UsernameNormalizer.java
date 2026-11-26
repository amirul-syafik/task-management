package com.amirul.taskmanagement.user;

import java.util.Locale;
import java.util.Objects;

/** Converts user-provided names to their canonical stored representation. */
public final class UsernameNormalizer {

	private UsernameNormalizer() {
	}

	public static String normalize(String username) {
		return Objects.requireNonNull(username, "username must not be null")
				.strip()
				.toLowerCase(Locale.ROOT);
	}
}
