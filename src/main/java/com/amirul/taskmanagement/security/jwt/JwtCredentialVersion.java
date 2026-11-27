package com.amirul.taskmanagement.security.jwt;

import java.math.BigInteger;
import java.util.OptionalLong;

/** Parses the optional integral credential-version claim; absence is the legacy version zero. */
final class JwtCredentialVersion {
	private JwtCredentialVersion() {
	}

	static OptionalLong parse(Object value) {
		if (value == null) {
			return OptionalLong.of(0L);
		}
		long version;
		if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
			version = ((Number) value).longValue();
		} else if (value instanceof BigInteger integer) {
			try {
				version = integer.longValueExact();
			} catch (ArithmeticException exception) {
				return OptionalLong.empty();
			}
		} else {
			return OptionalLong.empty();
		}
		return version < 0 ? OptionalLong.empty() : OptionalLong.of(version);
	}
}
